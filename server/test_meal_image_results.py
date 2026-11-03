"""Opt-in semantic checks for the five user-photo Android acceptance results.

Set MEAL_IMAGE_RESULTS to a freshly captured results.json. This test never calls
an API and never includes the user's photos or credentials in the repository.
"""
import json
import math
import os
from pathlib import Path
import unittest


@unittest.skipUnless(os.environ.get("MEAL_IMAGE_RESULTS"), "User-photo results not supplied")
class MealImageResultsTest(unittest.TestCase):
    def test_visible_foods_and_no_hidden_rice(self):
        rows = json.loads(Path(os.environ["MEAL_IMAGE_RESULTS"]).read_text(encoding="utf-8"))
        self.assertEqual([1, 2, 3, 4, 5], [row["case"] for row in rows])
        # Broad visible categories, not an exact recipe/calorie ground truth.
        expected = {1: [r"밥", r"김치", r"상추|쌈채소"],
                    2: [r"면|국수", r"전"],
                    3: [r"묵", r"채소|야채", r"김치", r"국"],
                    4: [r"밥", r"계란|달걀", r"김치", r"찌개|국"],
                    5: [r"밥", r"미역", r"마카로니"]}
        for row in rows:
            with self.subTest(case=row["case"]):
                self.assertEqual("passed", row["status"])
                analysis = row["analysis"]
                names = " / ".join(item["name"] for item in analysis["items"])
                for pattern in expected[row["case"]]:
                    self.assertRegex(names, pattern)
                if row["case"] == 3:
                    self.assertNotRegex(names, r"밥|rice|bibimbap")
                calculated = sum(item["grams"] * item["kcal_per_100g"] / 100 for item in analysis["items"])
                self.assertTrue(math.isfinite(calculated))
                self.assertAlmostEqual(calculated, analysis["total_kcal"], delta=0.051)
                self.assertIn("추정", analysis["note"])


if __name__ == "__main__":
    unittest.main()
