from copy import deepcopy
import json
from pathlib import Path
import sys
import unittest

from routine_history_wire import compatible, verify

FIXTURES = Path(__file__).parent / "fixtures"
SOURCE = (FIXTURES / "history_v2.json").read_text(encoding="utf-8")
SERVER = "synthetic"
KEY = "history:5b424800000040008000000000000101"
CAPS = dict(server_id=SERVER, protocol=2, history_format=2)
BASE = dict(server_id=SERVER, protocol=2, revision=7, history_count=0, records={})


def request():
    frame = json.loads(SOURCE)
    del frame["revision"]
    frame["base_revision"] = BASE["revision"]
    return frame


class HistoryWireTest(unittest.TestCase):
    def test_first_history_requires_unchanged_parent_on_both_sides(self):
        start = dict(json.loads(SOURCE), revision=7, history_count=0)
        del start["records"][KEY]
        reply = json.loads(SOURCE)
        same = dict(start, revision=8)
        edited = deepcopy(same)
        edited["records"][KEY.replace("history:", "habit:")]["description"] = "changed"
        deleted = dict(same, records={})
        for other in (same, edited, deleted):
            for remote, local in ((reply, other), (other, reply)):
                with self.subTest(added_by_remote=remote is reply, records=list(other["records"])):
                    before = deepcopy((start, remote, local))
                    result = verify(SERVER, CAPS, start, remote, local=local)
                    self.assertEqual(before, (start, remote, local))
                    self.assertEqual(other is same, result is not None)

    def test_date_bounds(self):
        for day in ("1599-12-31", "1600-01-01", "1600-02-29"):
            frame = json.loads(SOURCE.replace("2026-10-13", day))
            self.assertEqual(day >= "1600-01-01", verify(SERVER, CAPS, BASE, frame) is not None)

    def test_request_length_counts_unicode_code_points(self):
        for count in (41, 80, 81):
            pending = dict(request(), request_id="🏃" * count)
            reply = dict(json.loads(SOURCE), request_id=pending["request_id"])
            self.assertEqual(count <= 80, compatible(SERVER, CAPS, BASE, pending))
            self.assertEqual(count <= 80, verify(SERVER, CAPS, BASE, reply, pending) is not None)

    def test_full_frame_numeric_boundary(self):
        vectors = json.loads((FIXTURES / "history_v2_numbers.json").read_text(encoding="utf-8"))
        notes = "a" * 100000
        frame = json.loads(SOURCE)
        records = frame["records"]
        habit = records[KEY.replace("history:", "habit:")]
        prefix = KEY.replace("history:", "entry:") + ":"
        for day in range(168):
            records[prefix + str(day * 86400000)] = dict(value=2, notes=notes)
        last = records[prefix + str(167 * 86400000)]
        for literal, canonical in vectors:
            habit["targetValue"] = json.loads(literal)
            self.assertEqual(canonical, json.dumps(habit["targetValue"]))
            for extra in (0, 1):
                with self.subTest(literal=literal, extra=extra):
                    last["notes"] = notes[:62425 + 5 - len(canonical) + extra]
                    encoded = json.dumps(frame, separators=(",", ":"), ensure_ascii=False).encode()
                    self.assertEqual(16777216 + extra, len(encoded))
                    self.assertEqual(extra == 0, verify(SERVER, CAPS, BASE, frame) is not None)

    def test_compact_utf8_history_size(self):
        intro = "\u2028" * 180000
        limit = intro + "a" * (1024 * 1024 - 1646 - len(intro.encode()))
        for value in (intro, limit, limit + "a"):
            frame = json.loads(SOURCE)
            data = frame["records"][KEY]
            data["versions"][0]["intro"] = value
            size = len(json.dumps(data, ensure_ascii=False, separators=(",", ":")).encode())
            self.assertEqual(size, 1646 + len(value.encode()))
            self.assertEqual(size <= 1024 * 1024, verify(SERVER, CAPS, BASE, frame) is not None)

    def test_overflowing_target_is_rejected(self):
        bad = json.loads(SOURCE)
        bad["records"][KEY.replace("history:", "habit:")]["targetValue"] = 10**400
        before = deepcopy(bad)
        with self.subTest(stage="preflight"):
            self.assertFalse(compatible(SERVER, CAPS, bad))
        with self.subTest(stage="response"):
            self.assertIsNone(verify(SERVER, CAPS, BASE, bad))
        self.assertEqual(before, bad)

    def test_round_trip(self):
        reply = json.loads(SOURCE)
        for _ in range(2):
            records = verify(SERVER, CAPS, BASE, reply, request())
            self.assertEqual(reply["records"], records)
            self.assertIsNot(reply["records"][KEY], records[KEY])
            reply["records"] = records
        prefix = dict(json.loads(SOURCE), revision=7)
        data = prefix["records"][KEY]
        data["versions"].pop()
        data["checks"].pop()
        data.update(version_count=2, check_count=2)
        self.assertEqual(reply["records"], verify(SERVER, CAPS, prefix, reply, request()))

    def test_shared_rejections(self):
        for name, old, new in json.loads((FIXTURES / "history_v2_reject.json").read_text(encoding="utf-8")):
            with self.subTest(name=name):
                bad = json.loads(SOURCE.replace(old, "가" * 350000 if new == "@oversize" else new, 1))
                before = deepcopy((BASE, CAPS, bad))
                self.assertIsNone(verify(SERVER, CAPS, BASE, bad))
                self.assertEqual(before, (BASE, CAPS, bad))

    def test_stop_before_replay(self):
        pending = request()
        reply = json.loads(SOURCE)
        before = deepcopy((BASE, CAPS, pending, reply))
        self.assertTrue(compatible(SERVER, CAPS, BASE, pending))
        for old in (None, {}, dict(CAPS, protocol=1), dict(CAPS, history_format=1), dict(CAPS, server_id="other")):
            self.assertFalse(compatible(SERVER, old, BASE, pending))
        for old in (dict(pending, protocol=1), dict(pending, base_revision=6)):
            self.assertFalse(compatible(SERVER, CAPS, BASE, old))
        self.assertIsNone(verify(SERVER, CAPS, BASE, None, pending))
        self.assertIsNone(verify(SERVER, CAPS, BASE, dict(reply, request_id="other"), pending))
        lost_entry = json.loads(SOURCE)
        del lost_entry["records"]["entry:5b424800000040008000000000000101:1791936000000"]
        self.assertIsNone(verify(SERVER, CAPS, BASE, lost_entry, pending))
        cut = json.loads(SOURCE)
        cut["records"][KEY]["checks"].pop()
        cut["records"][KEY]["check_count"] = 2
        self.assertIsNone(verify(SERVER, CAPS, BASE, cut, pending))
        self.assertIsNone(verify(SERVER, CAPS, reply, dict(cut, revision=9)))
        self.assertIsNone(verify(SERVER, CAPS, reply, dict(BASE, revision=9)))
        fork = dict(json.loads(SOURCE.replace("도입", "다른 도입")), revision=9)
        self.assertIsNone(verify(SERVER, CAPS, reply, fork))
        self.assertIsNone(verify(SERVER, CAPS, BASE, reply, local=fork))
        self.assertEqual(before, (BASE, CAPS, pending, reply))


if __name__ == "__main__":
    if sys.argv[1:] == ["--echo"]:
        frame = json.loads(sys.stdin.buffer.read())
        result = verify(SERVER, CAPS, BASE, frame, request())
        if result is None:
            raise ValueError("Rejected Kotlin frame")
        print(json.dumps(result))
    else:
        unittest.main()
