import copy
import http.client
import json
from pathlib import Path
import sqlite3
import ssl
import tempfile
import threading
import unittest

from loop_server import Store, encode, make_server, prepare_identity

UUID = "5b424800000040008000000000000001"
HABIT = "habit:" + UUID
ENTRY = "entry:" + UUID + ":1792540800000"


def habit():
    return dict(name="근력운동", description="", question="", freqNum=2, freqDen=7, color=11,
                position=0, archived=False, type=0, targetType=0, targetValue=0.0, unit="", reminder=None, category="exercise")


class ServerTest(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.data = Path(self.folder.name)
        self.store = Store(self.data / "central.db")

    def tearDown(self):
        self.folder.cleanup()

    def request(self, records, request_id="first", revision=0):
        return dict(request_id=request_id, server_id=self.store.snapshot()["server_id"], base_revision=revision, records=records)

    def test_retry_after_response_loss_is_idempotent_and_restart_persists(self):
        request = self.request({HABIT: habit(), ENTRY: dict(value=2, notes="보존")})
        status, first = self.store.commit(request)
        self.assertEqual(200, status)
        self.assertEqual((200, first), self.store.commit(request))
        self.assertEqual(1, first["revision"])
        self.assertEqual(first, Store(self.store.path).snapshot())
        with self.store.connect() as db:
            self.assertEqual(2, db.execute("SELECT count(*) FROM history").fetchone()[0])
            self.assertEqual(("근력운동", "exercise"), db.execute("SELECT name,category FROM habits").fetchone())
            self.assertEqual((1792540800000, 2, "보존"), db.execute("SELECT timestamp,value,notes FROM entries").fetchone())

    def test_stale_revision_cannot_overwrite_and_id_cannot_change_content(self):
        request = self.request({HABIT: habit()})
        self.store.commit(request)
        self.assertEqual(409, self.store.commit(self.request({}, "stale"))[0])
        changed = copy.deepcopy(request); changed["records"][HABIT]["name"] = "altered"
        with self.assertRaises(ValueError):
            self.store.commit(changed)
        self.assertEqual("근력운동", self.store.snapshot()["records"][HABIT]["name"])

    def test_project_category_round_trip_preserves_focus_records(self):
        project = habit()
        project.update(name="집중 시간", category="project", type=1, unit="분", targetValue=60.0)
        status, snapshot = self.store.commit(self.request({HABIT: project, ENTRY: dict(value=45000, notes="집중 기록")}))
        self.assertEqual(200, status)
        self.assertEqual("project", snapshot["records"][HABIT]["category"])
        self.assertEqual(45000, Store(self.store.path).snapshot()["records"][ENTRY]["value"])

    def test_invalid_batch_rolls_back_all_records(self):
        bad = self.request({HABIT: habit(), ENTRY: dict(value=2, notes=123)})
        with self.assertRaises(ValueError):
            self.store.commit(bad)
        self.assertEqual({}, self.store.snapshot()["records"])

    def test_delete_records_and_keep_auditable_history(self):
        self.store.commit(self.request({HABIT: habit(), ENTRY: dict(value=2, notes="old")}))
        self.assertEqual(200, self.store.commit(self.request({}, "delete", 1))[0])
        self.assertEqual({}, self.store.snapshot()["records"])
        with self.store.connect() as db:
            self.assertEqual(2, db.execute("SELECT count(*) FROM history WHERE current IS NULL").fetchone()[0])

    def test_orphan_entry_cannot_be_committed(self):
        with self.assertRaises(ValueError):
            self.store.commit(self.request({ENTRY: dict(value=2, notes="") }))

    def test_backup_is_consistent_and_does_not_overwrite(self):
        self.store.commit(self.request({HABIT: habit()}))
        a, b = self.store.backup(), self.store.backup()
        self.assertNotEqual(a, b)
        with sqlite3.connect(a) as db:
            self.assertEqual("ok", db.execute("PRAGMA integrity_check").fetchone()[0])
            self.assertEqual(1, db.execute("SELECT count(*) FROM records").fetchone()[0])

    def test_real_https_authentication_and_commit(self):
        token, cert, key = prepare_identity(self.data, 0)
        server = make_server(self.store, token, ("127.0.0.1", 0), cert, key)
        worker = threading.Thread(target=server.serve_forever, daemon=True); worker.start()
        try:
            context = ssl.create_default_context(cafile=str(cert))
            client = http.client.HTTPSConnection("127.0.0.1", server.server_port, context=context, timeout=5)
            client.request("GET", "/v1/snapshot")
            response = client.getresponse(); self.assertEqual(401, response.status); response.read(); client.close()
            client = http.client.HTTPSConnection("127.0.0.1", server.server_port, context=context, timeout=5)
            client.request("POST", "/v1/commit", encode(self.request({HABIT: habit()})).encode(),
                           {"Authorization": "Bearer " + token, "Content-Type": "application/json"})
            response = client.getresponse(); self.assertEqual(200, response.status)
            self.assertEqual("근력운동", json.loads(response.read())["records"][HABIT]["name"])
            client.close()
        finally:
            server.shutdown(); server.server_close(); worker.join()


if __name__ == "__main__":
    unittest.main()
