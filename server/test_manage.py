import contextlib
import errno
import io
import json
import os
from pathlib import Path
import sqlite3
import sys
import tempfile
import threading
import unittest
from unittest.mock import Mock, patch
from urllib.error import HTTPError

from loop_server import Store, make_server, prepare_identity
from manage import backup_records, current_state, diff_counts, history, history_target, main, read_only, restore_plan, restore_records, rewind
from test_server import ek, hk, keys, records, uid


class ManageTest(unittest.TestCase):
    def setUp(self):
        environment = patch.dict(os.environ)
        environment.start()
        self.addCleanup(environment.stop)
        os.environ.pop("LOOP_BACKUP_COPY", None)
        self.folder = tempfile.TemporaryDirectory()
        self.data = Path(self.folder.name)
        self.store = Store(self.data / "central.db")
        self.states = [self.store.snapshot()["records"]]

    def tearDown(self):
        self.folder.cleanup()

    def commit(self, values, confirm=False):
        snapshot = self.store.snapshot()
        request = dict(request_id=f"r{len(self.states)}", server_id=snapshot["server_id"],
                       base_revision=snapshot["revision"], records=values)
        if confirm:
            request["confirm_bulk_delete"] = True
        status, result = self.store.commit(request)
        self.assertEqual(200, status)
        self.states.append(result["records"])
        return result

    def build_history(self):
        renamed = records([1], [(1, 3)])
        renamed[hk(1)]["name"] = "이름 변경"
        self.commit(records([1]))
        self.commit(renamed)
        self.commit(records([2, 3], [(2, 2)]), confirm=True)
        self.commit(records([2, 3, 4], [(2, 1)]))

    def test_edits_rejected_after_a_concurrent_commit(self):
        self.commit(records([1], [(1, 1)]))
        for args in (("rename", uid(1), "CLI name"),
                     ("entry", uid(1), "2026-10-21", "0", "--notes", "CLI notes")):
            with self.subTest(action=args[0]):
                snapshot = self.store.snapshot()
                newer = self.store.snapshot()["records"]
                newer[hk(1)]["name"] = f"Concurrent {args[0]}"
                newer[ek(1, 0)]["notes"] = f"Concurrent notes for {args[0]}"

                def request(path, body=None):
                    if path == "/v1/snapshot":
                        return snapshot
                    self.assertEqual("/v1/commit", path)
                    self.assertEqual(snapshot["revision"], body["base_revision"])
                    self.commit(newer)
                    status, result = self.store.commit(body)
                    self.assertEqual((409, {"error": "revision_changed"}), (status, result))
                    raise HTTPError(path, status, "Conflict", {}, io.BytesIO(json.dumps(result).encode()))

                call = Mock(side_effect=request)
                with patch("manage.client", return_value=call), patch.object(sys, "argv", ("manage.py", *args)), \
                        contextlib.redirect_stdout(io.StringIO()) as output, self.assertRaises(SystemExit) as error:
                    main()
                self.assertIn("Change was not saved", str(error.exception.code))
                self.assertIn("check the latest PC records", str(error.exception.code))
                self.assertEqual("", output.getvalue())
                self.assertEqual(["/v1/snapshot", "/v1/commit"], [request.args[0] for request in call.call_args_list])
                current = self.store.snapshot()
                self.assertEqual(snapshot["revision"] + 1, current["revision"])
                self.assertEqual(newer, current["records"])

    def store_request(self, path, body=None):
        if path == "/v1/snapshot":
            return self.store.snapshot()
        self.assertEqual("/v1/commit", path)
        status, result = self.store.commit(body)
        self.assertEqual(200, status)
        return result

    def test_edits_print_saved_revision_after_success(self):
        self.commit(records([1]))
        for revision, args in ((2, ("rename", uid(1), "CLI name")),
                               (3, ("entry", uid(1), "2026-10-21", "2", "--notes", "CLI notes"))):
            with self.subTest(action=args[0]), patch("manage.client", return_value=self.store_request), \
                    patch.object(sys, "argv", ("manage.py", *args)), contextlib.redirect_stdout(io.StringIO()) as output:
                self.assertIsNone(main())
                self.assertEqual(f"Saved revision: {revision}\n", output.getvalue())
        current = self.store.snapshot()["records"]
        self.assertEqual("CLI name", current[hk(1)]["name"])
        self.assertEqual(dict(value=2, notes="CLI notes"), current[ek(1, 0)])

    def test_entry_rejects_invalid_dates_before_commit(self):
        before = self.commit(records([1]))
        for date in ("2025-02-29", "1899-12-31", "2200-01-02"):
            with self.subTest(date=date):
                call = Mock(side_effect=self.store_request)
                args = ("manage.py", "entry", uid(1), date, "2")
                with patch("manage.client", return_value=call), patch.object(sys, "argv", args), \
                        contextlib.redirect_stderr(io.StringIO()) as stderr, self.assertRaises(SystemExit) as error:
                    main()
                self.assertEqual(2, error.exception.code)
                self.assertIn("YYYY-MM-DD", stderr.getvalue())
                self.assertNotIn("/v1/commit", [request.args[0] for request in call.call_args_list])
                self.assertEqual(before["revision"], self.store.snapshot()["revision"])

    def test_entry_saves_leap_day_and_date_limits_at_utc_midnight(self):
        self.commit(records([1]))
        for date, stamp in (("2024-02-29", 1_709_164_800_000), ("1900-01-01", -2_208_988_800_000),
                            ("2200-01-01", 7_258_118_400_000)):
            args = ("manage.py", "entry", uid(1), date, "2")
            with self.subTest(date=date), patch("manage.client", return_value=self.store_request), \
                    patch.object(sys, "argv", args), contextlib.redirect_stdout(io.StringIO()):
                main()
                self.assertIn(f"entry:{uid(1)}:{stamp}", self.store.snapshot()["records"])

    def test_entry_rejects_invalid_check_values(self):
        initial = records([1], [(1, 1)])
        initial[ek(1, 0)]["notes"] = "original"
        before = self.commit(initial)
        for value in (1, 4):
            with self.subTest(value=value):
                call = Mock(side_effect=self.store_request)
                args = ("manage.py", "entry", uid(1), "2026-10-21", str(value), "--notes", "replacement")
                with patch("manage.client", return_value=call), patch.object(sys, "argv", args), \
                        contextlib.redirect_stderr(io.StringIO()) as stderr, self.assertRaises(SystemExit) as error:
                    main()
                self.assertEqual(2, error.exception.code)
                self.assertIn("-1, 0, 2, or 3", stderr.getvalue())
                call.assert_called_once_with("/v1/snapshot")
                self.assertEqual(before, self.store.snapshot())

    def test_entry_rejects_out_of_range_numerical_values_before_commit(self):
        initial = records([1], [(1, 1)])
        initial[hk(1)]["type"] = 1
        initial[ek(1, 0)]["notes"] = "original"
        before = self.commit(initial)
        for value in (-2, 2_147_483_648):
            with self.subTest(value=value):
                call = Mock(side_effect=self.store_request)
                args = ("manage.py", "entry", uid(1), "2026-10-21", str(value), "--notes", "replacement")
                with patch("manage.client", return_value=call), patch.object(sys, "argv", args), \
                        contextlib.redirect_stderr(io.StringIO()) as stderr, self.assertRaises(SystemExit) as error:
                    main()
                self.assertEqual(2, error.exception.code)
                self.assertIn("-1 to 2147483647", stderr.getvalue())
                call.assert_called_once_with("/v1/snapshot")
                self.assertEqual(before, self.store.snapshot())

    def test_entry_preserves_notes_unless_explicitly_changed(self):
        initial = records([1, 2])
        initial[hk(2)]["type"] = 1
        self.commit(initial)
        for index in (1, 2):
            for value, options, expected in ((0, (), ""), (2, ("--notes", "A"), "A"),
                                             (0, (), "A"), (2, ("--notes", "B"), "B"),
                                             (0, ("--notes", ""), "")):
                args = ("manage.py", "entry", uid(index), "2026-10-21", str(value), *options)
                with self.subTest(habit=index, value=value, notes=expected), patch("manage.client", return_value=self.store_request), \
                        patch.object(sys, "argv", args), contextlib.redirect_stdout(io.StringIO()):
                    main()
                    self.assertEqual(dict(value=value, notes=expected), self.store.snapshot()["records"][ek(index, 0)])

    def test_entry_saves_check_states_and_raw_numerical_values(self):
        initial = records([1, 2])
        initial[hk(2)]["type"] = 1
        self.commit(initial)

        def entry(index, value, *options):
            args = ("manage.py", "entry", uid(index), "2026-10-21", str(value), *options)
            with patch("manage.client", return_value=self.store_request), patch.object(sys, "argv", args), \
                    contextlib.redirect_stdout(io.StringIO()):
                main()
            return self.store.snapshot()["records"]

        for index, values in ((1, (0, 2, 3, -1)), (2, (0, 1, 2, 1000, 2_147_483_647))):
            for value in values:
                with self.subTest(habit=index, value=value):
                    saved = entry(index, value, "--notes", "note")
                    self.assertEqual(dict(value=value, notes="note"), saved[ek(index, 0)])
        self.assertNotIn(ek(1, 0), entry(1, -1))
        self.assertNotIn(ek(2, 0), entry(2, -1))

    def test_other_http_errors_keep_the_original_exception(self):
        self.commit(records([1]))
        for status, body in ((409, b'{"error":"server_changed"}'),
                             (409, b'{"error":"bulk_delete_blocked"}'),
                             (409, b'not JSON'), (409, b'[]'),
                             (500, b'{"error":"revision_changed"}')):
            with self.subTest(status=status, body=body):
                failure = HTTPError("/v1/commit", status, "Error", {}, io.BytesIO(body))
                call = Mock(side_effect=[self.store.snapshot(), failure])
                with patch("manage.client", return_value=call), \
                        patch.object(sys, "argv", ("manage.py", "rename", uid(1), "CLI name")), \
                        contextlib.redirect_stdout(io.StringIO()) as output, self.assertRaises(HTTPError) as error:
                    main()
                self.assertIs(failure, error.exception)
                self.assertEqual("", output.getvalue())
                self.assertEqual(2, call.call_count)

    def test_rewind_undoes_newest_rows_first(self):
        current = {"a": {"v": 3}, "c": {"v": 1}}
        rows = [("a", json.dumps({"v": 2})), ("c", None), ("a", json.dumps({"v": 1})), ("b", json.dumps({"v": 9}))]
        self.assertEqual({"a": {"v": 1}, "b": {"v": 9}}, rewind(current, rows))
        self.assertEqual({"a": {"v": 3}, "c": {"v": 1}}, current)

    def test_every_past_revision_is_reconstructed_read_only(self):
        self.build_history()
        with contextlib.closing(read_only(self.store.path)) as db:
            server_id, revision, current = current_state(db)
            self.assertEqual((self.store.snapshot()["server_id"], 4), (server_id, revision))
            for target in range(revision + 1):
                with self.subTest(revision=target):
                    self.assertEqual(self.states[target], history_target(db, target, revision, current))
            for invalid in (-1, revision + 1):
                with self.assertRaises(ValueError):
                    history_target(db, invalid, revision, current)
            with self.assertRaises(sqlite3.OperationalError):
                db.execute("DELETE FROM records")

    def test_history_lists_counts_without_record_contents(self):
        self.build_history()
        with contextlib.closing(read_only(self.store.path)) as db:
            rows = history(db, 2)
        self.assertEqual([4, 3], [row[0] for row in rows])
        # Revision 3 removes habit 1 and its three entries, adds habits 2 and 3 and two entries.
        self.assertEqual((8, 4), rows[1][2:])
        self.assertEqual((2, 1), rows[0][2:])
        self.assertFalse(any("이름 변경" in str(value) for row in rows for value in row))

    def test_backup_target_and_preview_change_counts(self):
        self.commit(records([1, 2], [(1, 4)]))
        backup = self.store.backup()
        self.commit(records([3]), confirm=True)
        self.assertEqual(self.states[1], backup_records(backup, self.store.snapshot()["server_id"]))
        _, revision, current, target = restore_plan(self.data, backup=backup)
        self.assertEqual((2, self.states[1]), (revision, target))
        self.assertEqual((6, 0, 1), diff_counts(current, target))
        self.assertEqual(2, self.store.snapshot()["revision"])

    def apply_restore(self, request):
        args = ["manage.py", "--data", str(self.data), "restore", "--revision", "0", "--apply", "--expect-revision", "1"]
        with patch("manage.client", return_value=request), patch.object(sys, "argv", args), \
                contextlib.redirect_stdout(io.StringIO()):
            main()

    def test_restore_copies_pre_restore_backup(self):
        before = self.commit(records([1]))
        folder = self.data / "copy"
        os.environ["LOOP_BACKUP_COPY"] = str(folder)
        self.apply_restore(self.store_request)
        local, = (self.data / "backups").glob("pre-restore-*.db")
        self.assertEqual(local.read_bytes(), (folder / local.name).read_bytes())
        self.assertEqual(before["records"], backup_records(local, before["server_id"]))
        self.assertEqual(self.states[0], self.store.snapshot()["records"])

    def test_restore_without_copy_folder_only_backs_up_locally(self):
        self.commit(records([1]))
        with patch.object(Store, "backup", autospec=True, side_effect=Store.backup) as backup:
            self.apply_restore(self.store_request)
        self.assertIsNone(backup.call_args.kwargs.get("copy_to"))
        self.assertEqual(1, len(list((self.data / "backups").glob("pre-restore-*.db"))))
        self.assertFalse((self.data / "copy").exists())

    def test_restore_copy_failure_prevents_commit(self):
        before = self.commit(records([1]))
        blocked = self.data / "blocked"
        blocked.touch()
        os.environ["LOOP_BACKUP_COPY"] = str(blocked)
        request = Mock(side_effect=self.store_request)
        with self.assertRaises(FileExistsError):
            self.apply_restore(request)
        request.assert_not_called()
        self.assertEqual(before, self.store.snapshot())

    def test_restore_interrupted_copy_leaves_no_partial_backup(self):
        before = self.commit(records([1]))
        folder = self.data / "copy"
        os.environ["LOOP_BACKUP_COPY"] = str(folder)
        request = Mock(side_effect=self.store_request)

        def interrupted_copy(source, destination):
            Path(destination).write_bytes(source.read_bytes()[:512])
            raise OSError(errno.ENOSPC, "No space left on device")

        with patch("loop_server.shutil.copy2", side_effect=interrupted_copy), self.assertRaises(OSError) as error:
            self.apply_restore(request)
        self.assertEqual(errno.ENOSPC, error.exception.errno)
        request.assert_not_called()
        self.assertEqual(before, self.store.snapshot())
        local, = (self.data / "backups").glob("pre-restore-*.db")
        self.assertEqual(before["records"], backup_records(local, before["server_id"]))
        self.assertEqual([], [(p.name, p.stat().st_size) for p in folder.iterdir()])

    def test_preview_writes_nothing_and_apply_commits_a_forward_revision(self):
        self.build_history()
        token, cert, key = prepare_identity(self.data, 0)
        server = make_server(self.store, token, ("127.0.0.1", 0), cert, key)
        worker = threading.Thread(target=server.serve_forever, daemon=True); worker.start()
        try:
            with contextlib.redirect_stdout(io.StringIO()) as output:
                self.assertIsNone(restore_records(self.data, server.server_port, revision=2))
            self.assertIn("Changes: add 4, change 0, delete 4", output.getvalue())
            self.assertIn("Preview only", output.getvalue())
            self.assertEqual(4, self.store.snapshot()["revision"])
            self.assertFalse((self.data / "backups").exists())
            self.assertIn("--expect-revision 4", output.getvalue())
            # Applying needs the previewed revision; a different one means the counts changed unseen.
            with contextlib.redirect_stdout(io.StringIO()), self.assertRaises(SystemExit):
                restore_records(self.data, server.server_port, revision=2, apply=True, expect_revision=3)
            self.assertEqual(4, self.store.snapshot()["revision"])
            self.assertFalse((self.data / "backups").exists())
            with contextlib.redirect_stdout(io.StringIO()):
                result = restore_records(self.data, server.server_port, revision=2, apply=True, expect_revision=4)
            self.assertEqual(5, result["revision"])
            self.assertEqual(self.states[2], self.store.snapshot()["records"])
            self.assertEqual(1, len(list((self.data / "backups").glob("pre-restore-*.db"))))
            with contextlib.redirect_stdout(io.StringIO()) as output:
                restore_records(self.data, server.server_port, revision=2, apply=True, expect_revision=5)
            self.assertIn("Nothing to restore", output.getvalue())
            self.assertEqual(5, self.store.snapshot()["revision"])
        finally:
            server.shutdown(); server.server_close(); worker.join()

    def test_invalid_restore_target_is_rejected_before_any_write(self):
        self.commit(records([1]))
        with sqlite3.connect(self.data / "broken.db") as db:
            db.execute("CREATE TABLE records (key TEXT PRIMARY KEY, payload TEXT NOT NULL)")
            db.execute("INSERT INTO records VALUES (?, ?)", (next(iter(keys([], [(5, 1)]))), json.dumps(dict(value=2, notes=""))))
        with self.assertRaises(ValueError):
            restore_plan(self.data, backup=self.data / "broken.db")
        with self.assertRaises(FileNotFoundError):
            restore_plan(self.data, backup=self.data / "missing.db")
        # Another PC's DB, or a file whose records are a view, would silently replace every record.
        other = Store(self.data / "other" / "central.db")
        other.commit(dict(request_id="o", server_id=other.snapshot()["server_id"], base_revision=0, records=records([2])))
        with contextlib.closing(sqlite3.connect(self.data / "view.db")) as db, db:
            db.execute("CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL)")
            db.execute("INSERT INTO meta VALUES ('server_id', ?)", (self.store.snapshot()["server_id"],))
            db.execute("CREATE VIEW records AS SELECT 'k' AS key, '{}' AS payload")
        for foreign in (other.backup(), self.data / "view.db"):
            with self.subTest(backup=foreign.name), self.assertRaises(ValueError):
                restore_plan(self.data, backup=foreign)
        self.assertEqual(1, self.store.snapshot()["revision"])


if __name__ == "__main__":
    unittest.main()
