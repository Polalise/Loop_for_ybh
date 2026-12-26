"""Private Loop sync service. Only this process opens the central SQLite file."""
from __future__ import annotations

import argparse
import hashlib
import hmac
import ipaddress
import json
import math
import os
import secrets
import shutil
import socket
import sqlite3
import ssl
import sys
import uuid
from contextlib import closing
from datetime import datetime, timedelta, timezone
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path

MAX_BODY = 16 * 1024 * 1024
HANDSHAKE_TIMEOUT = 10
REQUEST_TIMEOUT = 30
CATEGORIES = {None, "exercise", "nutrition", "life", "project"}
COMMIT_FIELDS = {"request_id", "server_id", "base_revision", "records"}
CONFIRM_FIELD = "confirm_bulk_delete"
# Same limits as the app's SyncGuard; both test suites share these boundary values.
BULK_MIN_HABITS = 2
BULK_MIN_ENTRIES = 5
# Request IDs remembered for retries. An older retry falls through to the revision check and gets 409,
# so the app recomputes instead of applying the same change twice.
REQUEST_KEEP = 1000
# Startup backups kept per folder; meal photos live in the same DB, so each copy can be large.
# Manual and pre-restore backups use other names and are never deleted automatically.
BACKUP_KEEP = 14
STARTUP_BACKUP = "central"


def encode(value):
    return json.dumps(value, ensure_ascii=False, sort_keys=True, separators=(",", ":"), allow_nan=False)


def _habit_of(key):
    return "habit:" + key.split(":")[1]


def bulk_loss(old_keys, new_keys):
    """Return (removed habits, removed entries); entries of a removed habit are counted with that habit."""
    old_keys, new_keys = set(old_keys), set(new_keys)
    removed_habits = sum(1 for key in old_keys if key.startswith("habit:") and key not in new_keys)
    removed_entries = sum(1 for key in old_keys
                          if key.startswith("entry:") and key not in new_keys and _habit_of(key) in new_keys)
    return removed_habits, removed_entries


def is_bulk(old_keys, new_keys):
    """True when one save would remove a large share of the records, as after a replaced or restored DB."""
    old_keys, new_keys = set(old_keys), set(new_keys)
    old_habits = {key for key in old_keys if key.startswith("habit:")}
    if old_habits and not old_habits & new_keys:
        return True
    removed_habits, removed_entries = bulk_loss(old_keys, new_keys)
    if removed_habits >= BULK_MIN_HABITS and removed_habits * 2 >= len(old_habits):
        return True
    kept_entries = sum(1 for key in old_keys if key.startswith("entry:") and _habit_of(key) in new_keys)
    return removed_entries >= BULK_MIN_ENTRIES and removed_entries * 2 >= kept_entries


def rewind(records, changes):
    """Undo history rows given newest first. A NULL previous value means the key did not exist yet."""
    target = dict(records)
    for key, previous in changes:
        if previous is None:
            target.pop(key, None)
        else:
            target[key] = json.loads(previous)
    return target


def validate(records):
    if not isinstance(records, dict) or len(records) > 100_000:
        raise ValueError("Invalid record collection")
    for key, item in records.items():
        if not isinstance(key, str) or not isinstance(item, dict):
            raise ValueError("Invalid record")
        parts = key.split(":")
        if len(parts) not in (2, 3) or len(parts[1]) != 32:
            raise ValueError("Invalid UUID")
        try:
            uuid.UUID(hex=parts[1])
        except ValueError:
            raise ValueError("Invalid UUID") from None
        if parts[0] == "habit" and len(parts) == 2:
            expected = {"name", "description", "question", "freqNum", "freqDen", "color", "position", "archived", "type", "targetType", "targetValue", "unit", "reminder", "category"}
            if set(item) != expected:
                raise ValueError("Invalid habit fields")
            for field in ("name", "description", "question", "unit"):
                if not isinstance(item[field], str) or len(item[field]) > 100_000:
                    raise ValueError("Invalid habit text")
            if not item["name"].strip() or item["category"] not in CATEGORIES:
                raise ValueError("Invalid habit/category")
            for field in ("freqNum", "freqDen", "color", "position", "type", "targetType"):
                if type(item[field]) is not int:
                    raise ValueError("Invalid habit number")
            if not 1 <= item["freqNum"] <= item["freqDen"] <= 3650 or not 0 <= item["color"] < 20 or item["position"] < 0:
                raise ValueError("Invalid frequency/color/position")
            if item["type"] not in (0, 1) or item["targetType"] not in (0, 1) or type(item["archived"]) is not bool:
                raise ValueError("Invalid habit type")
            if type(item["targetValue"]) not in (int, float) or not math.isfinite(item["targetValue"]):
                raise ValueError("Invalid target")
            reminder = item["reminder"]
            if reminder is not None and (not isinstance(reminder, dict) or set(reminder) != {"hour", "minute", "days"} or
                    any(type(reminder[x]) is not int for x in reminder) or not 0 <= reminder["hour"] < 24 or
                    not 0 <= reminder["minute"] < 60 or not 0 <= reminder["days"] < 128):
                raise ValueError("Invalid reminder")
        elif parts[0] == "entry" and len(parts) == 3:
            try:
                day = int(parts[2])
            except ValueError:
                raise ValueError("Invalid date") from None
            if str(day) != parts[2] or day % 86_400_000 != 0 or not -2_208_988_800_000 <= day <= 7_258_118_400_000:
                raise ValueError("Invalid date")
            if set(item) != {"value", "notes"} or type(item["value"]) is not int or not -1 <= item["value"] <= 2_147_483_647:
                raise ValueError("Invalid entry")
            if not isinstance(item["notes"], str) or len(item["notes"]) > 100_000:
                raise ValueError("Invalid notes")
            if "habit:" + parts[1] not in records:
                raise ValueError("Entry has no habit; resolve deletion conflict first")
        else:
            raise ValueError("Invalid key")


class Store:
    def __init__(self, path: Path):
        self.path = path
        path.parent.mkdir(parents=True, exist_ok=True)
        with self.connect() as db:
            db.executescript("""
                CREATE TABLE IF NOT EXISTS meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
                CREATE TABLE IF NOT EXISTS records (key TEXT PRIMARY KEY, payload TEXT NOT NULL);
                CREATE TABLE IF NOT EXISTS requests (id TEXT PRIMARY KEY, digest TEXT NOT NULL, response TEXT NOT NULL);
                CREATE TABLE IF NOT EXISTS history (revision INTEGER NOT NULL, key TEXT NOT NULL, previous TEXT, current TEXT, changed_at TEXT NOT NULL);
                CREATE VIEW IF NOT EXISTS habits AS SELECT substr(key,7) AS uuid,
                    json_extract(payload,'$.name') AS name, json_extract(payload,'$.category') AS category,
                    json_extract(payload,'$.archived') AS archived, payload FROM records WHERE key LIKE 'habit:%';
                CREATE VIEW IF NOT EXISTS entries AS SELECT substr(key,7,32) AS habit_uuid,
                    CAST(substr(key,40) AS INTEGER) AS timestamp,
                    json_extract(payload,'$.value') AS value, json_extract(payload,'$.notes') AS notes
                    FROM records WHERE key LIKE 'entry:%';
            """)
            db.execute("INSERT OR IGNORE INTO meta VALUES ('server_id', ?)", (str(uuid.uuid4()),))
            db.execute("INSERT OR IGNORE INTO meta VALUES ('revision', '0')")
            # Older servers cached a full snapshot per request (about 400MB a year); keep only its revision.
            compacted = db.execute("UPDATE requests SET response=json_object('revision', json_extract(response, '$.revision')) "
                                   "WHERE json_valid(response) AND json_type(response, '$.records') IS NOT NULL").rowcount
        if compacted:
            self.vacuum()

    def vacuum(self):
        db = sqlite3.connect(self.path, timeout=15, isolation_level=None)
        try:
            db.execute("VACUUM")
        finally:
            db.close()

    def connect(self):
        db = sqlite3.connect(self.path, timeout=15)
        db.execute("PRAGMA journal_mode=WAL")
        db.execute("PRAGMA synchronous=FULL")
        return db

    @staticmethod
    def _snapshot(db):
        meta = dict(db.execute("SELECT key,value FROM meta"))
        return {"protocol": 1, "server_id": meta["server_id"], "revision": int(meta["revision"]),
                "records": {key: json.loads(payload) for key, payload in db.execute("SELECT key,payload FROM records ORDER BY key")}}

    def snapshot(self):
        with self.connect() as db:
            db.execute("BEGIN")
            return self._snapshot(db)

    @classmethod
    def _snapshot_at(cls, db, revision):
        """The snapshot right after `revision` was saved, rebuilt from the current records and history."""
        snapshot = cls._snapshot(db)
        if type(revision) is not int or not 0 <= revision <= snapshot["revision"]:
            raise ValueError("Cached revision is no longer available")
        if revision < snapshot["revision"]:
            rows = db.execute("SELECT key, previous FROM history WHERE revision > ? ORDER BY revision DESC, rowid DESC", (revision,))
            snapshot["records"] = dict(sorted(rewind(snapshot["records"], rows).items()))
            snapshot["revision"] = revision
        return snapshot

    def commit(self, request):
        if not isinstance(request, dict) or set(request) not in (COMMIT_FIELDS, COMMIT_FIELDS | {CONFIRM_FIELD}):
            raise ValueError("Invalid request fields")
        if CONFIRM_FIELD in request and request[CONFIRM_FIELD] is not True:
            raise ValueError("Invalid bulk delete confirmation")
        request_id = request["request_id"]
        if not isinstance(request_id, str) or len(request_id) > 80 or not request_id:
            raise ValueError("Invalid request ID")
        if type(request["base_revision"]) is not int:
            raise ValueError("Invalid revision")
        validate(request["records"])
        digest = hashlib.sha256(encode(request).encode()).hexdigest()
        with self.connect() as db:
            db.execute("BEGIN IMMEDIATE")
            cached = db.execute("SELECT digest,response FROM requests WHERE id=?", (request_id,)).fetchone()
            if cached:
                if not hmac.compare_digest(cached[0], digest):
                    raise ValueError("Request ID reused with different content")
                # The retry gets the same snapshot as the first answer, even if other saves came after it.
                return 200, self._snapshot_at(db, json.loads(cached[1])["revision"])
            before = self._snapshot(db)
            if request["server_id"] != before["server_id"]:
                return 409, {"error": "server_changed"}
            if request["base_revision"] != before["revision"]:
                return 409, {"error": "revision_changed"}
            old, new = before["records"], request["records"]
            if CONFIRM_FIELD not in request and is_bulk(old, new):
                # Not cached: the same request ID may come back with an explicit confirmation.
                habits, entries = bulk_loss(old, new)
                return 409, {"error": "bulk_delete_blocked", "habits": habits, "entries": entries}
            changed = [key for key in old.keys() | new.keys() if old.get(key) != new.get(key)]
            if changed:
                revision = before["revision"] + 1
                stamp = datetime.now(timezone.utc).isoformat()
                for key in sorted(changed):
                    previous = encode(old[key]) if key in old else None
                    current = encode(new[key]) if key in new else None
                    db.execute("INSERT INTO history VALUES (?,?,?,?,?)", (revision, key, previous, current, stamp))
                    if current is None:
                        db.execute("DELETE FROM records WHERE key=?", (key,))
                    else:
                        db.execute("INSERT OR REPLACE INTO records VALUES (?,?)", (key, current))
                db.execute("UPDATE meta SET value=? WHERE key='revision'", (str(revision),))
            response = self._snapshot(db)
            db.execute("INSERT INTO requests VALUES (?,?,?)", (request_id, digest, encode({"revision": response["revision"]})))
            db.execute("DELETE FROM requests WHERE rowid <= (SELECT MAX(rowid) FROM requests) - ?", (REQUEST_KEEP,))
            return 200, response

    def backup(self, label=STARTUP_BACKUP, keep=None, copy_to=None):
        """Online SQLite backup to data/backups/<label>-<UTC time>.db. With `keep`, only that many of <label> stay."""
        folder = self.path.parent / "backups"
        folder.mkdir(exist_ok=True)
        target = folder / (datetime.now(timezone.utc).strftime(f"{label}-%Y%m%dT%H%M%S-%f.db"))
        with self.connect() as source, closing(sqlite3.connect(target)) as destination:
            source.backup(destination)
        if copy_to is not None:
            # Another disk or a synced folder, so one disk failure does not take every copy.
            copy_to.mkdir(parents=True, exist_ok=True)
            # Publish the .db only after the copy has completed on the destination disk.
            temporary = copy_to / f"{target.name}.{uuid.uuid4().hex}.tmp"
            try:
                shutil.copy2(target, temporary)
                temporary.replace(copy_to / target.name)
            finally:
                temporary.unlink(missing_ok=True)
            if keep:
                prune_backups(copy_to, label, keep)
        if keep:
            prune_backups(folder, label, keep)
        return target


def prune_backups(folder: Path, label: str, keep: int):
    """Keep the newest backups with valid, fixed-width UTC timestamps."""
    import re

    pattern = re.compile(rf"{re.escape(label)}-([0-9]{{8}}T[0-9]{{6}}-[0-9]{{6}})\.db")
    backups = []
    for path in folder.iterdir():
        match = pattern.fullmatch(path.name)
        if not match or path.is_symlink() or not path.is_file():
            continue
        try:
            datetime.strptime(match[1], "%Y%m%dT%H%M%S-%f")
        except ValueError:
            continue
        backups.append(path)
    for old in sorted(backups)[:-keep]:
        old.unlink()


def prepare_identity(data: Path, port: int):
    from cryptography import x509
    from cryptography.hazmat.primitives import hashes, serialization
    from cryptography.hazmat.primitives.asymmetric import rsa
    from cryptography.x509.oid import NameOID
    data.mkdir(parents=True, exist_ok=True)
    (data / "runtime.json").write_text(encode({"python": sys.executable, "port": port}), encoding="utf-8")
    token_path, cert_path, key_path = data / "token.txt", data / "server.crt", data / "server.key"
    if not token_path.exists():
        token_path.write_text(secrets.token_urlsafe(32), encoding="utf-8")
    if not cert_path.exists() and not key_path.exists():
        key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "Loop PC private server")])
        now = datetime.now(timezone.utc)
        cert = (x509.CertificateBuilder().subject_name(name).issuer_name(name).public_key(key.public_key())
                .serial_number(x509.random_serial_number()).not_valid_before(now - timedelta(minutes=5))
                .not_valid_after(now + timedelta(days=3650))
                .add_extension(x509.SubjectAlternativeName([x509.DNSName("localhost"), x509.IPAddress(ipaddress.ip_address("127.0.0.1")),
                                                           x509.IPAddress(ipaddress.ip_address("10.0.2.2"))]), critical=False)
                .sign(key, hashes.SHA256()))
        key_path.write_bytes(key.private_bytes(serialization.Encoding.PEM, serialization.PrivateFormat.PKCS8, serialization.NoEncryption()))
        cert_path.write_bytes(cert.public_bytes(serialization.Encoding.PEM))
    cert = x509.load_pem_x509_certificate(cert_path.read_bytes())
    fingerprint = cert.fingerprint(hashes.SHA256()).hex()
    token = token_path.read_text(encoding="utf-8").strip()
    server_id = Store(data / "central.db").snapshot()["server_id"]
    endpoints = {"emulator": f"https://10.0.2.2:{port}"}
    for address in sorted({result[4][0] for result in socket.getaddrinfo(socket.gethostname(), None, socket.AF_INET)}):
        if not address.startswith(("127.", "169.254.")):
            endpoints[address] = f"https://{address}:{port}"
    for label, url in endpoints.items():
        (data / f"connection-{label}.json").write_text(encode({"url": url, "token": token, "fingerprint": fingerprint, "server_id": server_id}), encoding="utf-8")
    return token, cert_path, key_path


class TLSThreadingServer(ThreadingHTTPServer):
    """Runs the TLS handshake in each request thread, so a silent client cannot stop accept() for everyone."""
    daemon_threads = True

    def __init__(self, address, handler, context=None):
        self.tls = context
        super().__init__(address, handler)

    def finish_request(self, request, client_address):
        if self.tls is None:
            super().finish_request(request, client_address)
            return
        request.settimeout(HANDSHAKE_TIMEOUT)
        try:
            secure = self.tls.wrap_socket(request, server_side=True)
        except (ssl.SSLError, OSError):
            return  # The handshake failed or timed out; the plain socket is closed by the caller.
        try:
            super().finish_request(secure, client_address)
        finally:
            self.shutdown_request(secure)


def make_server(store: Store, token: str, address, cert=None, key=None):
    from meals import MealError, MealService
    meals = MealService(store)

    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"
        # Idle keep-alive or a stalled request line releases its thread instead of waiting forever.
        timeout = REQUEST_TIMEOUT

        def log_message(self, fmt, *args):
            # Never log headers, connection keys, request bodies, or personal records.
            pass

        def reply(self, status, body):
            payload = encode(body).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(payload)))
            self.send_header("Cache-Control", "no-store")
            # Finish a successful response by its Content-Length. Keeping TLS open
            # lets older Android clients drain buffered records before disconnecting.
            self.send_header("Connection", "keep-alive" if status == 200 else "close")
            self.end_headers()
            self.wfile.write(payload)
            self.close_connection = status != 200

        def authorized(self):
            self.connection.settimeout(20)
            if not hmac.compare_digest(self.headers.get("Authorization", ""), "Bearer " + token):
                self.reply(401, {"error": "unauthorized"})
                return False
            return True

        def do_GET(self):
            if self.authorized():
                if self.path == "/v1/snapshot":
                    self.reply(200, store.snapshot())
                else:
                    self.reply(404, {"error": "not_found"})

        def do_POST(self):
            if not self.authorized():
                return
            if self.path not in ("/v1/commit", "/v1/meals/sync", "/v1/meals/analyze"):
                self.reply(404, {"error": "not_found"})
                return
            try:
                length = int(self.headers.get("Content-Length", "0"))
                if not 0 < length <= MAX_BODY:
                    self.reply(413, {"error": "body_too_large"})
                    return
                body = self.rfile.read(length)
                if len(body) != length:
                    raise ValueError("Incomplete request")
                request = json.loads(body)
                if self.path == "/v1/commit":
                    status, result = store.commit(request)
                else:
                    result = meals.sync(request) if self.path.endswith("/sync") else meals.analysis(request)
                    result.update(protocol=1, server_id=store.snapshot()["server_id"])
                    status = 200
                self.reply(status, result)
            except MealError as error:
                self.reply(error.status, {"error": error.code})
            except (ValueError, TypeError, KeyError, OverflowError) as error:
                # Validation messages name the rule that failed (no record contents), so the app can show why.
                self.reply(400, {"error": "invalid_request", "detail": str(error)[:200]})
            except sqlite3.Error:
                self.reply(503, {"error": "database_unavailable"})

    context = None
    if cert:
        context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
        context.minimum_version = ssl.TLSVersion.TLSv1_2
        context.load_cert_chain(cert, key)
    return TLSThreadingServer(address, Handler, context)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, default=Path(__file__).resolve().parent / "data")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=8765)
    parser.add_argument("--backup", action="store_true", help="make a manual backup (never deleted automatically) and exit")
    parser.add_argument("--backup-copy", type=Path, default=os.environ.get("LOOP_BACKUP_COPY") or None,
                        help="also copy each backup to this folder, e.g. on another disk (env LOOP_BACKUP_COPY)")
    parser.add_argument("--prepare", action="store_true")
    args = parser.parse_args()
    token, cert, key = prepare_identity(args.data, args.port)
    store = Store(args.data / "central.db")
    copy_to = Path(args.backup_copy) if args.backup_copy else None
    if args.backup:
        print(store.backup("manual", copy_to=copy_to))
        return
    if args.prepare:
        print("Connection files prepared in", args.data)
        return
    store.backup(keep=BACKUP_KEEP, copy_to=copy_to)
    server = make_server(store, token, (args.host, args.port), cert, key)
    pid_file = args.data / "server.pid"
    pending_pid = pid_file.with_name(f"server-{os.getpid()}.pid.tmp")
    pending_pid.write_text(str(os.getpid()))
    pending_pid.replace(pid_file)
    print(f"Loop PC HTTPS server listening on {args.host}:{args.port}", flush=True)
    print("Database:", store.path.resolve(), flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()
        if pid_file.exists() and pid_file.read_text().strip() == str(os.getpid()):
            pid_file.unlink()


if __name__ == "__main__":
    main()
