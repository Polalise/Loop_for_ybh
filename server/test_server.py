from contextlib import closing
import copy
import http.client
import json
from pathlib import Path
import socket
import sqlite3
import ssl
import tempfile
import threading
import time
import unittest
from unittest import mock

from loop_server import BACKUP_KEEP, Store, bulk_loss, encode, is_bulk, make_server, prepare_identity

UUID = "5b424800000040008000000000000001"
HABIT = "habit:" + UUID
ENTRY = "entry:" + UUID + ":1792540800000"
DAY = 86_400_000


def habit():
    return dict(name="근력운동", description="", question="", freqNum=2, freqDen=7, color=11,
                position=0, archived=False, type=0, targetType=0, targetValue=0.0, unit="", reminder=None, category="exercise")


def uid(index):
    return f"5b4248000000400080000000000001{index:02d}"


def hk(index):
    return "habit:" + uid(index)


def ek(index, day):
    return f"entry:{uid(index)}:{1792540800000 + day * DAY}"


def keys(habits=(), entries=()):
    """habits: indexes; entries: (habit index, day count) pairs -> entries on days 0..count-1."""
    return {hk(i) for i in habits} | {ek(i, d) for i, count in entries for d in range(count)}


def records(habits=(), entries=()):
    return {key: (habit() if key.startswith("habit:") else dict(value=2, notes="")) for key in keys(habits, entries)}


# Shared with uhabits-android SyncGuardTest: (old, new, removed habits, removed entries, bulk).
BULK_VECTORS = [
    (keys(), keys(), 0, 0, False),
    (keys(), keys([1]), 0, 0, False),
    (keys([1]), keys(), 1, 0, True),
    (keys([1]), keys([2]), 1, 0, True),
    (keys([1, 2]), keys([1]), 1, 0, False),
    (keys([1, 2, 3]), keys([1]), 2, 0, True),
    (keys([1, 2, 3, 4]), keys([1, 2]), 2, 0, True),
    (keys([1, 2, 3, 4, 5]), keys([1, 2, 3]), 2, 0, False),
    (keys([1, 2], [(1, 10), (2, 2)]), keys([2], [(2, 2)]), 1, 0, False),
    (keys([1], [(1, 10)]), keys([1], [(1, 6)]), 0, 4, False),
    (keys([1], [(1, 10)]), keys([1], [(1, 5)]), 0, 5, True),
    (keys([1], [(1, 11)]), keys([1], [(1, 6)]), 0, 5, False),
    (keys([1, 2, 3], [(1, 10)]), keys([1, 2], [(1, 4)]), 1, 6, True),
    (keys([1], [(1, 2)]), keys([1, 2], [(1, 2)]), 0, 0, False),
]


class ServerTest(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.data = Path(self.folder.name)
        self.store = Store(self.data / "central.db")

    def tearDown(self):
        self.folder.cleanup()

    def request(self, records, request_id="first", revision=0, confirm=False):
        request = dict(request_id=request_id, server_id=self.store.snapshot()["server_id"], base_revision=revision, records=records)
        if confirm:
            request["confirm_bulk_delete"] = True
        return request

    def cached(self, request_id):
        with self.store.connect() as db:
            return db.execute("SELECT count(*) FROM requests WHERE id=?", (request_id,)).fetchone()[0]

    def test_bulk_rule_matches_shared_boundary_vectors(self):
        for old, new, habits, entries, bulk in BULK_VECTORS:
            with self.subTest(old=len(old), new=len(new), habits=habits, entries=entries):
                self.assertEqual((habits, entries), bulk_loss(old, new))
                self.assertEqual(bulk, is_bulk(old, new))

    def test_bulk_delete_without_confirmation_is_rejected_without_changes(self):
        self.store.commit(self.request(records([1, 2, 3], [(1, 3)])))
        before = self.store.snapshot()
        status, body = self.store.commit(self.request(records([1], [(1, 3)]), "bulk", 1))
        self.assertEqual((409, {"error": "bulk_delete_blocked", "habits": 2, "entries": 0}), (status, body))
        self.assertEqual(before, self.store.snapshot())
        self.assertEqual(0, self.cached("bulk"))
        with self.store.connect() as db:
            self.assertEqual(6, db.execute("SELECT count(*) FROM history").fetchone()[0])

    def test_confirmed_bulk_delete_is_saved_and_retry_is_idempotent(self):
        self.store.commit(self.request(records([1, 2, 3])))
        rejected = self.request(records([1]), "bulk", 1)
        self.assertEqual(409, self.store.commit(rejected)[0])
        confirmed = self.request(records([1]), "bulk", 1, confirm=True)
        status, first = self.store.commit(confirmed)
        self.assertEqual((200, 2), (status, first["revision"]))
        self.assertEqual({hk(1)}, set(first["records"]))
        self.assertEqual((200, first), self.store.commit(confirmed))
        self.assertEqual(2, self.store.snapshot()["revision"])
        with self.assertRaises(ValueError):
            self.store.commit(rejected)

    def test_deleting_one_habit_with_its_entries_is_not_bulk(self):
        self.store.commit(self.request(records([1, 2], [(1, 10), (2, 2)])))
        status, snapshot = self.store.commit(self.request(records([2], [(2, 2)]), "one", 1))
        self.assertEqual(200, status)
        self.assertEqual(keys([2], [(2, 2)]), set(snapshot["records"]))

    def test_many_entries_of_a_remaining_habit_are_blocked(self):
        self.store.commit(self.request(records([1], [(1, 10)])))
        status, body = self.store.commit(self.request(records([1], [(1, 5)]), "five", 1))
        self.assertEqual((409, "bulk_delete_blocked", 5), (status, body["error"], body["entries"]))
        self.assertEqual(200, self.store.commit(self.request(records([1], [(1, 6)]), "four", 1))[0])

    def test_confirmation_must_be_exactly_true(self):
        self.store.commit(self.request(records([1, 2, 3])))
        for value in (False, "true", 1, None, [True]):
            request = self.request(records([1]), "bad", 1)
            request["confirm_bulk_delete"] = value
            with self.subTest(value=value), self.assertRaises(ValueError):
                self.store.commit(request)
        extra = self.request(records([1]), "extra", 1, confirm=True)
        extra["force"] = True
        with self.assertRaises(ValueError):
            self.store.commit(extra)
        self.assertEqual(1, self.store.snapshot()["revision"])

    def test_server_and_revision_checks_come_before_bulk_check(self):
        self.store.commit(self.request(records([1, 2, 3])))
        other_server = dict(self.request({}, "server", 1), server_id="00000000-0000-4000-8000-000000000000")
        self.assertEqual((409, {"error": "server_changed"}), self.store.commit(other_server))
        self.assertEqual((409, {"error": "revision_changed"}), self.store.commit(self.request({}, "stale", 0)))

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
        self.assertEqual(409, self.store.commit(self.request({}, "delete", 1))[0])
        self.assertEqual(200, self.store.commit(self.request({}, "delete", 1, confirm=True))[0])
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
        with closing(sqlite3.connect(a)) as db:
            self.assertEqual("ok", db.execute("PRAGMA integrity_check").fetchone()[0])
            self.assertEqual(1, db.execute("SELECT count(*) FROM records").fetchone()[0])

    def cached_response(self, request_id):
        with closing(self.store.connect()) as db:
            return db.execute("SELECT response FROM requests WHERE id=?", (request_id,)).fetchone()[0]

    def test_request_cache_keeps_only_the_revision(self):
        self.store.commit(self.request(records([1, 2], [(1, 30)])))
        self.assertEqual('{"revision":1}', self.cached_response("first"))

    def test_retry_after_later_saves_gets_the_original_snapshot(self):
        first_request = self.request(records([1], [(1, 3)]))
        _, first = self.store.commit(first_request)
        changed = records([1, 2], [(1, 2), (2, 1)]); changed[hk(1)]["name"] = "바뀐 이름"
        self.assertEqual(200, self.store.commit(self.request(changed, "second", 1))[0])
        self.assertEqual(2, self.store.snapshot()["revision"])
        self.assertEqual((200, first), self.store.commit(first_request))

    def test_old_full_snapshot_cache_is_compacted_on_start(self):
        request = self.request(records([1], [(1, 3)]))
        _, first = self.store.commit(request)
        with closing(self.store.connect()) as db, db:
            db.execute("UPDATE requests SET response=? WHERE id='first'", (encode(first),))
        restarted = Store(self.store.path)
        self.assertEqual('{"revision":1}', self.cached_response("first"))
        self.assertEqual((200, first), restarted.commit(request))

    def test_old_request_ids_are_pruned_and_an_old_retry_is_refused(self):
        with mock.patch("loop_server.REQUEST_KEEP", 2):
            requests = []
            for index in range(4):
                requests.append(self.request(records([1], [(1, index + 1)]), f"r{index}", index))
                self.assertEqual(200, self.store.commit(requests[-1])[0])
            with closing(self.store.connect()) as db:
                kept = [row[0] for row in db.execute("SELECT id FROM requests ORDER BY rowid")]
            self.assertEqual(["r2", "r3"], kept)
            # A forgotten retry meets the revision check instead of being applied a second time.
            self.assertEqual((409, {"error": "revision_changed"}), self.store.commit(requests[0]))
            self.assertEqual(4, self.store.snapshot()["revision"])

    def test_startup_backups_rotate_and_copy_but_manual_ones_stay(self):
        manual = self.store.backup("manual")
        copies = self.data / "other-disk"
        made = [self.store.backup(keep=3, copy_to=copies) for _ in range(5)]
        folder = self.data / "backups"
        self.assertEqual([p.name for p in made[-3:]], sorted(p.name for p in folder.glob("central-*.db")))
        self.assertEqual([p.name for p in made[-3:]], sorted(p.name for p in copies.glob("central-*.db")))
        self.assertTrue(manual.exists())

    def test_startup_pruning_counts_only_valid_timestamps_in_both_folders(self):
        copies = self.data / "other-disk"
        folders = (self.data / "backups", copies)
        startup = [f"central-20000229T120000-{i:06d}.db" for i in range(15)]
        protected = {
            "central-000-personal.db", "central-19990229T120000-000000.db",
            "central-19990101T240000-000000.db", "central-19990101T120000-123.db",
            "central-zzz.db", "manual-19990101T120000-000000.db",
            "pre-restore-19990101T120000-000000.db",
        }
        for folder in folders:
            folder.mkdir()
            for name in protected.union(startup):
                (folder / name).touch()

        latest = self.store.backup(keep=BACKUP_KEEP, copy_to=copies)
        expected = protected.union(startup[-13:], {latest.name})
        for folder in folders:
            with self.subTest(folder=folder):
                self.assertEqual(expected, {p.name for p in folder.iterdir()})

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
            client = http.client.HTTPSConnection("127.0.0.1", server.server_port, context=context, timeout=5)
            client.request("POST", "/v1/commit", encode(self.request({}, "wipe", 1)).encode(),
                           {"Authorization": "Bearer " + token, "Content-Type": "application/json"})
            response = client.getresponse(); self.assertEqual(409, response.status)
            self.assertEqual({"error": "bulk_delete_blocked", "habits": 1, "entries": 0}, json.loads(response.read()))
            client.close()
            self.assertEqual(1, len(self.store.snapshot()["records"]))
        finally:
            server.shutdown(); server.server_close(); worker.join()

    def https(self, port, cert, method, path, token, body=None):
        context = ssl.create_default_context(cafile=str(cert))
        client = http.client.HTTPSConnection("127.0.0.1", port, context=context, timeout=3)
        try:
            client.request(method, path, None if body is None else encode(body).encode(),
                           {"Authorization": "Bearer " + token, "Content-Type": "application/json"})
            response = client.getresponse()
            return response.status, json.loads(response.read())
        finally:
            client.close()

    def test_silent_tcp_client_does_not_block_other_requests(self):
        token, cert, key = prepare_identity(self.data, 0)
        server = make_server(self.store, token, ("127.0.0.1", 0), cert, key)
        worker = threading.Thread(target=server.serve_forever, daemon=True); worker.start()
        silent = socket.create_connection(("127.0.0.1", server.server_port))  # never sends a ClientHello
        try:
            time.sleep(0.3)
            self.assertEqual(200, self.https(server.server_port, cert, "GET", "/v1/snapshot", token)[0])
        finally:
            silent.close()
            server.shutdown(); server.server_close(); worker.join()

    def test_rejected_commit_explains_the_rule_without_record_contents(self):
        token, cert, key = prepare_identity(self.data, 0)
        server = make_server(self.store, token, ("127.0.0.1", 0), cert, key)
        worker = threading.Thread(target=server.serve_forever, daemon=True); worker.start()
        try:
            unnamed = habit(); unnamed.update(name=" ", description="비공개 메모")
            status, body = self.https(server.server_port, cert, "POST", "/v1/commit", token, self.request({HABIT: unnamed}))
            self.assertEqual((400, "invalid_request", "Invalid habit/category"), (status, body["error"], body["detail"]))
            self.assertNotIn("비공개", json.dumps(body, ensure_ascii=False))
        finally:
            server.shutdown(); server.server_close(); worker.join()


if __name__ == "__main__":
    unittest.main()
