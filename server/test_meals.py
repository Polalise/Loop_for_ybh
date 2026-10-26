import base64
import copy
import http.client
import io
import json
import random
import ssl
import tempfile
import threading
import unittest
import uuid
from pathlib import Path
from unittest.mock import patch
from PIL import Image

from loop_server import Store, make_server, prepare_identity
from meals import MealError, MealService, analyze, nutrition_match, total_kcal, validate_payload

_image = Image.new("RGB", (128, 128))
_image.putdata([((x * 13) % 256, (y * 7) % 256, 120) for y in range(128) for x in range(128)])
_bytes = io.BytesIO(); _image.save(_bytes, "JPEG")
PHOTO = base64.b64encode(_bytes.getvalue()).decode()


def payload():
    return dict(date="2026-10-26", title="점심", photo=PHOTO, confirmed=True,
                items=[dict(name="쌀밥", grams=150, kcal_per_100g=150, source="AI 추정")], note="중량 추정")


class MealTest(unittest.TestCase):
    def setUp(self):
        self.folder = tempfile.TemporaryDirectory()
        self.store = Store(Path(self.folder.name) / "central.db")
        self.service = MealService(self.store)
        self.id = str(uuid.uuid4())

    def tearDown(self):
        self.folder.cleanup()

    def change(self, value, version=0, meal_id=None):
        return dict(id=meal_id or self.id, base_version=version, payload=value)

    def sync(self, change=None, since=0):
        return self.service.sync(dict(server_id=self.store.snapshot()["server_id"], since=since, changes=[] if change is None else [change]))

    def test_create_retry_restart_conflict_and_delete(self):
        first = self.sync(self.change(payload()))
        self.assertEqual(1, first["accepted"][0]["version"])
        self.assertEqual(first, self.sync(self.change(payload())))
        self.service = MealService(Store(self.store.path))
        changed = payload(); changed["title"] = "저녁"
        conflict = self.sync(self.change(changed))
        self.assertEqual("점심", conflict["conflicts"][0]["payload"]["title"])
        accepted = self.sync(self.change(changed, 1))
        self.assertEqual(2, accepted["accepted"][0]["version"])
        deleted = self.sync(self.change(None, 2), since=2)
        self.assertIsNone(deleted["changes"][0]["payload"])
        self.assertEqual(deleted, self.sync(self.change(None, 2), since=2))
        self.assertEqual({}, self.store.snapshot()["records"])

    def test_changed_server_rejects_writes_without_mutation(self):
        request = dict(server_id=self.store.snapshot()["server_id"], since=0,
                       changes=[self.change(payload())])
        replacement = Store(Path(self.folder.name) / "replacement.db")
        service = MealService(replacement)
        with self.assertRaises(MealError) as error:
            service.sync(request)
        self.assertEqual((409, "server_changed"), (error.exception.status, error.exception.code))
        self.assertEqual([], service.sync(dict(server_id=replacement.snapshot()["server_id"], since=0, changes=[]))["changes"])
        with replacement.connect() as db:
            self.assertEqual("0", db.execute("SELECT value FROM meta WHERE key='meal_revision'").fetchone()[0])
        request.pop("server_id")
        with self.assertRaises(ValueError):
            service.sync(request)

    def test_validation_and_atomicity(self):
        for bad in (float("nan"), float("inf"), -1, 10001, True):
            value = payload(); value["items"][0]["grams"] = bad
            with self.assertRaises(ValueError):
                self.sync(self.change(value))
        value = payload(); value["photo"] = "not a jpeg"
        with self.assertRaises(ValueError):
            self.sync(self.change(value))
        self.assertEqual([], self.sync()["changes"])
        self.assertEqual(225, total_kcal(payload()["items"]))

    def test_pagination_no_data_loss_and_backup(self):
        for _ in range(13):
            self.sync(self.change(payload(), meal_id=str(uuid.uuid4())))
        first = self.sync()
        second = self.sync(since=first["cursor"])
        self.assertTrue(first["has_more"])
        self.assertFalse(second["has_more"])
        self.assertEqual(13, len(first["changes"]) + len(second["changes"]))
        backup = Store(self.store.backup())
        self.assertEqual(13, len(MealService(backup).sync(dict(server_id=self.store.snapshot()["server_id"], since=0, changes=[]))["changes"]) + 3)

    def test_analysis_request_id_deduplicates_but_not_different_photo(self):
        calls = []
        def fake(photo):
            calls.append(photo)
            return dict(items=payload()["items"], note="추정", total_kcal=225)
        self.service = MealService(self.store, fake)
        request = dict(request_id=str(uuid.uuid4()), photo=PHOTO)
        self.assertEqual(self.service.analysis(request), self.service.analysis(request))
        self.assertEqual(1, len(calls))
        request["photo"] = base64.b64encode(b"\xff\xd8\xffanother").decode()
        with self.assertRaises(ValueError):
            self.service.analysis(request)

    def test_upstream_failures_are_cached_and_lock_is_released(self):
        def fake(photo):
            raise MealError(502, "analysis_key_invalid")
        service = MealService(self.store, fake)
        request = dict(request_id=str(uuid.uuid4()), photo=PHOTO)
        for _ in range(2):
            with self.assertRaises(MealError) as error:
                service.analysis(request)
            self.assertEqual("analysis_key_invalid", error.exception.code)
        self.assertTrue(service.analysis_lock.acquire(False)); service.analysis_lock.release()

    def test_ai_response_validation_and_nutrition_fallback(self):
        output = dict(is_food=True, items=[{k: v for k, v in payload()["items"][0].items() if k != "source"}], note="사진 중량 추정")
        response = dict(status="completed", output=[dict(content=[dict(type="output_text", text=json.dumps(output))])])
        with patch("meals.verify_photo"), patch("meals.settings", return_value={"OPEN_AI_API_KEY": "test"}), patch("meals.remote_json", return_value=response):
            result = analyze(PHOTO)
        self.assertEqual(225, result["total_kcal"])
        self.assertIn("영양DB 미연결", result["note"])
        self.assertEqual("AI 추정", result["items"][0]["source"])
        output["items"][0]["grams"] = -100
        response["output"][0]["content"][0]["text"] = json.dumps(output)
        with patch("meals.verify_photo"), patch("meals.settings", return_value={"OPENAI_API_KEY": "test"}), patch("meals.remote_json", return_value=response):
            with self.assertRaises(MealError):
                analyze(PHOTO)

    def test_nutrition_exact_match_units_and_unmatched_names(self):
        rows = [dict(foodNm="쌀밥", nutConSrtrQua="50g", enerc="75")]
        with patch("meals.remote_json", return_value=dict(response=dict(body=dict(items=rows)))):
            self.assertEqual(150, nutrition_match("쌀밥", "test")["kcal_per_100g"])
            self.assertIsNone(nutrition_match("볶음밥", "test"))
            rows[0]["nutConSrtrQua"] = "100ml"
            self.assertIsNone(nutrition_match("쌀밥", "test"))

    def test_blank_and_malformed_photos_never_call_provider(self):
        from meals import verify_photo
        white = io.BytesIO(); Image.new("RGB", (128, 128), "white").save(white, "JPEG")
        with patch("meals.remote_json") as remote:
            with self.assertRaises(MealError) as error:
                analyze(base64.b64encode(white.getvalue()).decode())
            self.assertEqual("image_empty", error.exception.code)
            with self.assertRaises(ValueError):
                verify_photo(base64.b64encode(b"\xff\xd8\xffinvalid").decode())
            remote.assert_not_called()

    def test_non_food_classification_drops_hallucinated_items(self):
        output = dict(is_food=False, items=[{k: v for k, v in payload()["items"][0].items() if k != "source"}], note="음식이 아닙니다")
        response = dict(status="completed", output=[dict(content=[dict(type="output_text", text=json.dumps(output))])])
        with patch("meals.settings", return_value={"OPENAI_API_KEY": "test"}), patch("meals.remote_json", return_value=response):
            result = analyze(PHOTO)
        self.assertEqual([], result["items"])
        self.assertEqual(0, result["total_kcal"])

    def test_http_auth_bad_body_sync_and_redacted_provider_error(self):
        server = make_server(self.store, "private-token", ("127.0.0.1", 0))
        worker = threading.Thread(target=server.serve_forever, daemon=True); worker.start()
        def request(path, body, token="private-token"):
            client = http.client.HTTPConnection("127.0.0.1", server.server_port, timeout=5)
            client.request("POST", path, json.dumps(body), {"Authorization": "Bearer " + token})
            response = client.getresponse(); status, result = response.status, json.loads(response.read()); client.close()
            return status, result
        try:
            body = dict(server_id=self.store.snapshot()["server_id"], since=0, changes=[self.change(payload())])
            self.assertEqual(401, request("/v1/meals/sync", body, "bad")[0])
            wrong_server = dict(body, server_id=str(uuid.uuid4()))
            self.assertEqual((409, {"error": "server_changed"}), request("/v1/meals/sync", wrong_server))
            self.assertEqual([], self.sync()["changes"])
            self.assertEqual(400, request("/v1/meals/sync", {k: v for k, v in body.items() if k != "server_id"})[0])
            status, result = request("/v1/meals/sync", body)
            self.assertEqual(200, status); self.assertEqual(1, result["protocol"])
            self.assertEqual(self.store.snapshot()["server_id"], result["server_id"])
            self.assertEqual(400, request("/v1/meals/sync", dict(server_id=self.store.snapshot()["server_id"], since=-1, changes=[]))[0])
            with patch("meals.settings", return_value={}):
                status, result = request("/v1/meals/analyze", dict(request_id=str(uuid.uuid4()), photo=PHOTO))
                self.assertEqual(503, status); self.assertEqual({"error": "analysis_key_missing"}, result)
        finally:
            server.shutdown(); server.server_close(); worker.join()

    def test_large_photo_https_response_can_be_drained_and_connection_reused(self):
        image = Image.frombytes("RGB", (256, 256), random.Random(7).randbytes(256 * 256 * 3))
        raw = io.BytesIO(); image.save(raw, "JPEG", quality=80)
        value = payload(); value["photo"] = base64.b64encode(raw.getvalue()).decode()
        self.assertGreater(len(value["photo"]), 32000)
        token, cert, key = prepare_identity(self.store.path.parent, 0)
        server = make_server(self.store, token, ("127.0.0.1", 0), cert, key)
        worker = threading.Thread(target=server.serve_forever, daemon=True); worker.start()
        client = http.client.HTTPSConnection("127.0.0.1", server.server_port, context=ssl.create_default_context(cafile=str(cert)), timeout=5)
        try:
            for changes in ([self.change(value)], []):
                client.request("POST", "/v1/meals/sync", json.dumps(dict(server_id=self.store.snapshot()["server_id"], since=0, changes=changes)), {"Authorization": "Bearer " + token, "Content-Type": "application/json"})
                response = client.getresponse()
                self.assertEqual(200, response.status)
                self.assertEqual("keep-alive", response.getheader("Connection"))
                result = json.loads(response.read())
                self.assertEqual(value["photo"], result["changes"][0]["payload"]["photo"])
        finally:
            client.close(); server.shutdown(); server.server_close(); worker.join()


if __name__ == "__main__":
    unittest.main()
