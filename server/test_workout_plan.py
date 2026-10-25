import sqlite3
import unittest

from loop_server import validate
from workout_plan import ROOT, MIGRATION, LEGACY, install, plan


class WorkoutPlanTest(unittest.TestCase):
    def test_migration_matches_api_plan_and_preserves_old_entries(self):
        db = sqlite3.connect(':memory:')
        db.executescript((ROOT / 'uhabits-core/assets/main/migrations/26.sql').read_text(encoding='utf-8'))
        db.executescript('CREATE TABLE Habits (uuid TEXT); CREATE TABLE Repetitions (notes TEXT); INSERT INTO Repetitions VALUES (\'keep\');')
        db.executescript(MIGRATION.read_text(encoding='utf-8'))
        rows = db.execute('SELECT habit_uuid, name, description, freq_num, freq_den FROM RoutineTemplateItems ORDER BY position').fetchall()
        self.assertEqual(4, len(rows))
        for row, (key, habit) in zip(rows, plan().items()):
            self.assertEqual((key[6:], habit['name'], habit['description'], 1, 7), row)
        self.assertEqual('keep', db.execute('SELECT notes FROM Repetitions').fetchone()[0])

    def test_repeated_application_preserves_edits_records_and_custom_habits(self):
        old = dict(next(iter(plan().values())))
        old['name'] = 'Old workout'
        entry = 'entry:' + LEGACY[0] + ':1792540800000'
        before = {'habit:' + LEGACY[0]: old, entry: {'value': 2, 'notes': 'keep'}}
        result = install(before)
        validate(result)
        self.assertTrue(result['habit:' + LEGACY[0]]['archived'])
        self.assertFalse(before['habit:' + LEGACY[0]]['archived'])
        self.assertEqual(before[entry], result[entry])
        key = next(iter(plan()))
        result[key]['name'] = 'Personal name'
        self.assertEqual(result, install(result))


if __name__ == '__main__':
    unittest.main()
