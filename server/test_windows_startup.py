import http.client
import os
from pathlib import Path
import shutil
import socket
import subprocess
import sys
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
        root = Path(folder.name) / "server"
        root.mkdir()
        source = Path(__file__).resolve().parent
        for name in ("start.ps1", "stop.ps1", "meals.py"):
            shutil.copyfile(source / name, root / name)
        shutil.copyfile(source / "loop_server.py", root / "production_server.py")
        (root / "loop_server.py").write_text(SERVER_FIXTURE, encoding="ascii")

        with socket.socket() as reservation:
            reservation.bind(("127.0.0.1", 0))
            return root, reservation.getsockname()[1]

    def junction(self, link, target):
        _winapi.CreateJunction(str(target), str(link))
        self.addCleanup(link.rmdir)
        return link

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

    def snapshot(self, port):
        connection = http.client.HTTPConnection("127.0.0.1", port, timeout=2)
        try:
            connection.request("GET", "/v1/snapshot", headers={"Authorization": "Bearer synthetic"})
            response = connection.getresponse()
            self.assertEqual(response.status, 200)
            return response.read()
        finally:
            connection.close()

    def launch_server(self, root, *args):
        env = os.environ.copy()
        env.pop("LOOP_BACKUP_COPY", None)
        process = subprocess.Popen(
            [sys.executable, str(root / "loop_server.py"), *args],
            stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, env=env,
        )
        self.addCleanup(self.cleanup_script, process)
        return process

    def test_stop_quoted_data_path_ending_in_backslash(self):
        root, port = self.fixture()
        data = root / "data"
        data.mkdir()
        sentinel = data / "keep.txt"
        sentinel.write_bytes(b"synthetic sentinel")
        (root / "release-backup").touch()
        arguments = ("--data", str(data) + "\\", "--port", str(port))
        self.assertIn('\\\\"', subprocess.list2cmdline(arguments))
        server = self.launch_server(root, *arguments)
        child = self.child(root)
        self.assertIsNotNone(child)
        self.assertEqual(child[0], server.pid)
        pid_file = self.wait_for_marker(data, "server.pid", 10)
        self.assertIsNotNone(pid_file)
        self.assertEqual(int(pid_file.read_text()), server.pid)
        snapshot = self.snapshot(port)

        self.finish(self.invoke(root, "stop.ps1"), "")
        if server.poll() is None:
            self.assertEqual(self.snapshot(port), snapshot)
            self.fail(f"stop returned success while HTTP 200 persisted (PID file exists: {pid_file.exists()})")
        self.assertFalse(pid_file.exists())
        with self.assertRaises(ConnectionRefusedError):
            socket.create_connection(("127.0.0.1", port), timeout=4).close()

        self.finish(self.invoke(root, "start.ps1", "-Port", str(port)), "Loop server started.")
        restarted = self.child(root)
        self.assertIsNotNone(restarted)
        restarted_pid, restarted_handle = restarted
        self.assertEqual(int(pid_file.read_text()), restarted_pid)
        self.assertEqual(self.snapshot(port), snapshot)
        self.assertEqual(sentinel.read_bytes(), b"synthetic sentinel")
        self.finish(self.invoke(root, "stop.ps1"), "")
        self.assertEqual(_winapi.WaitForSingleObject(restarted_handle, 0), _winapi.WAIT_OBJECT_0)
        self.assertFalse(pid_file.exists())

    def test_stop_preserves_pid_when_ownership_is_unclear(self):
        root, port = self.fixture()
        data = root / "data"
        data.mkdir()
        (root / "release-backup").touch()
        # argparse accepts this abbreviation; the ownership check only handles exact options.
        server = self.launch_server(root, "--dat", str(data), "--port", str(port))
        pid_file = self.wait_for_marker(data, "server.pid", 10)
        self.assertIsNotNone(pid_file)
        self.assertEqual(int(pid_file.read_text()), server.pid)
        snapshot = self.snapshot(port)
        self.finish(self.invoke(root, "stop.ps1"), "Cannot verify ownership", success=False)
        self.assertIsNone(server.poll())
        self.assertEqual(int(pid_file.read_text()), server.pid)
        self.assertEqual(self.snapshot(port), snapshot)

    def test_stop_uses_last_data_argument(self):
        first, _ = self.fixture()
        second, port = self.fixture()
        first_data = first / "data"
        second_data = second / "data"
        for data in (first_data, second_data):
            data.mkdir()
            (data / "keep.txt").write_bytes(b"synthetic sentinel")
        (second / "release-backup").touch()

        server = self.launch_server(
            second, f"--data={first_data}", "--data", str(first_data),
            f"--data={second_data}", "--port", str(port),
        )
        first_pid = first_data / "server.pid"
        second_pid = second_data / "server.pid"
        self.assertIsNotNone(self.wait_for_marker(second_data, "server.pid", 10))
        self.assertEqual(int(second_pid.read_text()), server.pid)
        self.assertFalse(first_pid.exists())
        self.assertFalse((first_data / "central.db").exists())
        self.assertEqual(len(list((second_data / "backups").glob("central-*.db"))), 1)
        snapshot = self.snapshot(port)

        first_pid.write_text(str(server.pid))
        self.finish(self.invoke(first, "stop.ps1"), "")
        self.assertFalse(first_pid.exists())
        self.assertIsNone(server.poll(), "the stale PID stopped the server for the final --data")
        self.assertEqual(self.snapshot(port), snapshot)
        self.assertEqual(int(second_pid.read_text()), server.pid)
        for data in (first_data, second_data):
            self.assertEqual((data / "keep.txt").read_bytes(), b"synthetic sentinel")

        self.finish(self.invoke(second, "stop.ps1"), "")
        server.wait(timeout=5)
        self.assertFalse(second_pid.exists())

    def test_serialized_start_stop_restart_and_timeout(self):
        independent, independent_port = self.fixture()
        (independent / "release-backup").touch()
        kept_file = independent / "kept.txt"
        kept_file.write_bytes(b"synthetic sentinel")

        with self.subTest("overlapping start, stop and restart"):
            root, port = self.fixture()
            data = root / "data"
            data.mkdir()
            junction_root = self.junction(root.with_name("junction"), root)
            alias, _ = self.fixture()
            self.junction(alias / "data", data)
            pid_file = data / "server.pid"
            backups = data / "backups"
            first = self.invoke(root, "start.ps1", "-Port", str(port))
            child = self.child(root)
            self.assertIsNotNone(child, "server did not reach the startup-backup gate")
            pid, handle = child
            self.assertFalse(pid_file.exists())
            second = self.invoke(junction_root, "start.ps1", "-Port", str(port))
            third = self.invoke(alias, "start.ps1", "-Port", str(port))
            self.finish(
                self.invoke(independent, "start.ps1", "-Port", str(independent_port)),
                "Loop server started.",
            )
            self.assertIsNone(first[0].poll())
            # Give the second PowerShell time to enter start.ps1 while the first is gated.
            duplicate = self.child(root, timeout=2)
            alias_child = self.child(alias, timeout=0.2)
            self.assertIsNone(duplicate, "a second child reached the backup gate")
            self.assertIsNone(alias_child, "the data alias launched a child")
            self.assertIsNone(second[0].poll())
            self.assertIsNone(third[0].poll())
            (root / "release-backup").touch()
            self.finish(first, "Loop server started.")
            self.finish(second, "Loop server is already running.")
            self.finish(third, "Loop server is already running.")
            self.assertEqual(int(pid_file.read_text()), pid)
            self.assertEqual(len(list(root.glob("child-*"))), 1)
            self.assertEqual(len(list(backups.glob("central-*.db"))), 1)
            with socket.create_connection(("127.0.0.1", port), timeout=2):
                pass
            self.finish(self.invoke(alias, "stop.ps1"), "")
            self.assertEqual(_winapi.WaitForSingleObject(handle, 0), _winapi.WAIT_OBJECT_0)
            self.assertFalse(pid_file.exists())

            self.finish(self.invoke(junction_root, "start.ps1", "-Port", str(port)), "Loop server started.")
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
            junction_root = self.junction(root.with_name("junction"), root)
            (root / "hold-pid").touch()
            start = self.invoke(junction_root, "start.ps1", "-Port", str(port))
            child = self.child(root)
            self.assertIsNotNone(child)
            pid, handle = child
            (root / "release-backup").touch()
            pending = f"server-{pid}.pid.tmp"
            self.assertIsNotNone(self.wait_for_marker(root / "data", pending, 10))
            surviving_file = root / "data" / "keep.pid.tmp"
            surviving_file.write_bytes(b"other file")
            stop = self.invoke(root, "stop.ps1")
            with self.assertRaises(subprocess.TimeoutExpired):
                stop[0].wait(timeout=2)
            self.finish(start, "Loop server did not become ready.", success=False)
            self.finish(stop, "")
            self.assertEqual(_winapi.WaitForSingleObject(handle, 0), _winapi.WAIT_OBJECT_0)
            self.assertFalse((root / "data" / "server.pid").exists())
            self.assertFalse((root / "data" / pending).exists())
            self.assertEqual(surviving_file.read_bytes(), b"other file")

        with self.subTest("independent server and unrelated PID"):
            child = self.child(independent)
            self.assertIsNotNone(child)
            pid, handle = child
            independent_pid = independent / "data" / "server.pid"
            self.assertEqual(int(independent_pid.read_text()), pid)
            self.assertEqual(_winapi.WaitForSingleObject(handle, 0), _winapi.WAIT_TIMEOUT)
            self.assertEqual(kept_file.read_bytes(), b"synthetic sentinel")
            with socket.create_connection(("127.0.0.1", independent_port), timeout=2):
                pass

            foreign, _ = self.fixture()
            (foreign / "data").mkdir()
            stale_pid = foreign / "data" / "server.pid"
            stale_pid.write_text(str(pid))
            self.finish(self.invoke(foreign, "stop.ps1"), "")
            self.assertFalse(stale_pid.exists())
            self.assertEqual(int(independent_pid.read_text()), pid)
            self.assertEqual(_winapi.WaitForSingleObject(handle, 0), _winapi.WAIT_TIMEOUT)
            self.finish(self.invoke(independent, "stop.ps1"), "")
            self.assertEqual(_winapi.WaitForSingleObject(handle, 0), _winapi.WAIT_OBJECT_0)
