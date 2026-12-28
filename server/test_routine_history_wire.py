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
