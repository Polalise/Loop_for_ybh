import os
from pathlib import Path
import shutil
import socket
import subprocess
import tempfile
import time
import unittest
import uuid

if os.name == "nt":
    import _winapi


# Run the real server and backup without generating identity files. The gate
# holds each child at the same point before the startup backup and PID write.
SERVER_FIXTURE = """
import os
from pathlib import Path
import threading
import time

import production_server as server

root = Path(__file__).parent
watchdog = threading.Timer(55, os._exit, args=(1,))
watchdog.daemon = True
watchdog.start()
server.prepare_identity = lambda data, port: ("synthetic", None, None)
backup = server.Store.backup

def gated_backup(store, *args, **kwargs):
    (root / f"child-{os.getpid()}.started").touch()
    while not (root / "release-backup").exists():
        time.sleep(0.02)
    return backup(store, *args, **kwargs)

server.Store.backup = gated_backup

replace = Path.replace

def gated_publish(path, target):
    if Path(target).name == "server.pid" and (root / "hold-pid").exists():
        while True:
            time.sleep(0.02)
    return replace(path, target)

Path.replace = gated_publish
server.main()
"""


@unittest.skipUnless(os.name == "nt", "Windows PowerShell lifecycle test")
class WindowsStartupTest(unittest.TestCase):
    def fixture(self):
        folder = tempfile.TemporaryDirectory(prefix="loop startup ")
        self.addCleanup(folder.cleanup)
        root = Path(folder.name)
        source = Path(__file__).resolve().parent
        for name in ("start.ps1", "stop.ps1", "meals.py"):
            shutil.copyfile(source / name, root / name)
        shutil.copyfile(source / "loop_server.py", root / "production_server.py")
        (root / "loop_server.py").write_text(SERVER_FIXTURE, encoding="ascii")

        with socket.socket() as reservation:
            reservation.bind(("127.0.0.1", 0))
            return root, reservation.getsockname()[1]

    def invoke(self, root, script, *args):
        env = os.environ.copy()
        env.pop("LOOP_BACKUP_COPY", None)
        output = root / f"{script}-{uuid.uuid4().hex}.log"
        with output.open("wb") as log:
            process = subprocess.Popen(
                ["powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass",
                 "-File", str(root / script), *args],
                stdout=log, stderr=subprocess.STDOUT, env=env,
            )
        self.addCleanup(self.cleanup_script, process)
        return process, output

    @staticmethod
    def cleanup_script(process):
        if process.poll() is None:
            process.kill()
        process.wait(timeout=5)

    @staticmethod
    def wait_for_marker(root, pattern, timeout):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            marker = next(root.glob(pattern), None)
            if marker is not None:
                return marker
            time.sleep(0.02)

    def child(self, root, timeout=10):
        marker = self.wait_for_marker(root, "child-*.started", timeout)
        if marker is None:
            return None
        pid = int(marker.stem.split("-")[1])
        process_terminate = 0x0001
        handle = _winapi.OpenProcess(_winapi.SYNCHRONIZE | process_terminate, False, pid)
        self.addCleanup(self.cleanup_child, handle)
        marker.rename(marker.with_suffix(".seen"))
        return pid, handle

    @staticmethod
    def cleanup_child(handle):
        try:
            if _winapi.WaitForSingleObject(handle, 0) == _winapi.WAIT_TIMEOUT:
                _winapi.TerminateProcess(handle, 1)
                _winapi.WaitForSingleObject(handle, 5000)
        finally:
            _winapi.CloseHandle(handle)

    def finish(self, invocation, message, success=True):
        process, output = invocation
        exit_code = process.wait(timeout=45)
        log = output.read_text(errors="replace")
        self.assertEqual(exit_code == 0, success, log)
        self.assertIn(message, log)

    def test_serialized_start_stop_restart_and_timeout(self):
        with self.subTest("overlapping start, stop and restart"):
            root, port = self.fixture()
            pid_file = root / "data" / "server.pid"
            backups = root / "data" / "backups"
            first = self.invoke(root, "start.ps1", "-Port", str(port))
            child = self.child(root)
            self.assertIsNotNone(child, "server did not reach the startup-backup gate")
            pid, handle = child
            self.assertFalse(pid_file.exists())
            second = self.invoke(root, "start.ps1", "-Port", str(port))
            # Give the second PowerShell time to enter start.ps1 while the first is gated.
            self.assertIsNone(self.child(root, timeout=2), "a second child reached the backup gate")
            self.assertIsNone(second[0].poll())
            (root / "release-backup").touch()
            self.finish(first, "Loop server started.")
            self.finish(second, "Loop server is already running.")
            self.assertEqual(int(pid_file.read_text()), pid)
            self.assertEqual(len(list(root.glob("child-*"))), 1)
            self.assertEqual(len(list(backups.glob("central-*.db"))), 1)
            with socket.create_connection(("127.0.0.1", port), timeout=2):
                pass
            self.finish(self.invoke(root, "stop.ps1"), "")
            self.assertEqual(_winapi.WaitForSingleObject(handle, 0), _winapi.WAIT_OBJECT_0)
            self.assertFalse(pid_file.exists())

            self.finish(self.invoke(root, "start.ps1", "-Port", str(port)), "Loop server started.")
            child = self.child(root)
            self.assertIsNotNone(child)
            pid, handle = child
            self.assertEqual(int(pid_file.read_text()), pid)
            self.assertEqual(len(list(backups.glob("central-*.db"))), 2)
            self.finish(self.invoke(root, "stop.ps1"), "")
            self.assertEqual(_winapi.WaitForSingleObject(handle, 0), _winapi.WAIT_OBJECT_0)
            self.assertFalse(pid_file.exists())

        with self.subTest("timeout before PID publication"):
            root, port = self.fixture()
            (root / "hold-pid").touch()
            start = self.invoke(root, "start.ps1", "-Port", str(port))
            child = self.child(root)
            self.assertIsNotNone(child)
            pid, handle = child
            (root / "release-backup").touch()
            pending = f"server-{pid}.pid.tmp"
            self.assertIsNotNone(self.wait_for_marker(root / "data", pending, 10))
            self.finish(start, "Loop server did not become ready.", success=False)
            self.assertEqual(_winapi.WaitForSingleObject(handle, 0), _winapi.WAIT_OBJECT_0)
            self.assertFalse((root / "data" / "server.pid").exists())
            self.assertFalse((root / "data" / pending).exists())
