"""Regression tests for the synthetic protocol 1 interaction fixture."""
import unittest

from interaction_sync_fixture import InteractionState


class InteractionStateTest(unittest.TestCase):
    def setUp(self):
        self.state = InteractionState()

    def test_prefetches_cannot_invalidate_first_commit(self):
        for _ in range(5):
            self.assertEqual({"revision": 0, "records": {}}, self.state.snapshot())

        records = {"entry:synthetic:0": {"value": -1, "notes": "original"}}
        status, saved = self.state.commit({"base_revision": 0, "records": records})
        self.assertEqual(200, status)
        self.assertEqual({"revision": 1, "records": records}, saved)

    def test_stale_commit_is_rejected_without_writes(self):
        records = {"habit:synthetic": {"name": "original"}}
        status, saved = self.state.commit({"base_revision": 0, "records": records})
        self.assertEqual(200, status)

        stale = {"base_revision": 0, "records": {"entry:synthetic:0": {"value": 1}}}
        self.assertEqual((409, {"error": "revision_changed"}), self.state.commit(stale))
        self.assertEqual(saved, self.state.snapshot())
        self.assertEqual({"revision": 1, "records": records}, self.state.snapshot())

    def test_conflict_is_injected_only_once(self):
        initial = self.state.snapshot()
        records = {
            "habit:synthetic": {"name": "original"},
            "entry:synthetic:0": {"value": -1, "notes": "original"},
        }
        status, saved = self.state.commit({"base_revision": initial["revision"], "records": records})
        self.assertEqual(200, status)
        first_read = self.state.snapshot()
        self.assertEqual(saved, first_read)

        conflict = self.state.snapshot()
        self.assertEqual(2, conflict["revision"])
        self.assertEqual({"value": 0, "notes": "운동 시간을 저녁으로 변경"},
                         conflict["records"]["entry:synthetic:0"])
        self.assertEqual(records["habit:synthetic"], conflict["records"]["habit:synthetic"])
        self.assertEqual({"revision": 1, "records": records}, first_read)
        self.assertEqual(-1, saved["records"]["entry:synthetic:0"]["value"])
        self.assertEqual(conflict, self.state.snapshot())

        status, applied = self.state.commit({"base_revision": 2, "records": records})
        self.assertEqual(200, status)
        self.assertEqual({"revision": 3, "records": records}, applied)
        self.assertEqual(applied, self.state.snapshot())
        self.assertEqual(applied, self.state.snapshot())

    def test_current_revision_commits_round_trip(self):
        records = {"habit:synthetic": {"name": "first"}}
        status, saved = self.state.commit({"base_revision": 0, "records": records})
        self.assertEqual(200, status)
        self.assertEqual({"revision": 1, "records": records}, self.state.snapshot())

        updated = {"habit:synthetic": {"name": "updated"}}
        status, saved = self.state.commit({"base_revision": saved["revision"], "records": updated})
        self.assertEqual(200, status)
        self.assertEqual({"revision": 2, "records": updated}, saved)


if __name__ == "__main__":
    unittest.main()
