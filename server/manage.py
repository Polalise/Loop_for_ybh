"""Manage personal records through the authenticated local API, keeping sync history."""
import argparse
from contextlib import closing
from datetime import datetime, timezone
import json
import os
from pathlib import Path
import sqlite3
import ssl
import urllib.error
import urllib.request
import uuid

from loop_server import rewind


def client(data, port):
    token = (data / "token.txt").read_text().strip()
    context = ssl.create_default_context(cafile=str(data / "server.crt"))

    def call(path, body=None):
        request = urllib.request.Request(f"https://127.0.0.1:{port}{path}",
            data=json.dumps(body, ensure_ascii=False).encode() if body is not None else None,
            headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"})
        with urllib.request.urlopen(request, context=context, timeout=15) as response:
            return json.load(response)
    return call


def read_only(path):
    """Open a SQLite file that this process cannot change."""
    path = Path(path)
    if not path.is_file():
        raise FileNotFoundError(f"Database not found: {path}")
    db = sqlite3.connect(path.resolve().as_uri() + "?mode=ro", uri=True)
    # A backup file is untrusted input: no writes and no functions from its schema (views, triggers).
    db.execute("PRAGMA query_only=ON")
    db.execute("PRAGMA trusted_schema=OFF")
    return db


def history(db, limit):
    """(revision, time, changes, deletions) for the newest revisions. Record contents are not read."""
    return db.execute("SELECT revision, MIN(changed_at), COUNT(*), SUM(current IS NULL) FROM history "
                      "GROUP BY revision ORDER BY revision DESC LIMIT ?", (limit,)).fetchall()


def current_state(db):
    """Server ID, revision and records from one read transaction of the central DB."""
    db.execute("BEGIN")
    meta = dict(db.execute("SELECT key, value FROM meta WHERE key IN ('server_id', 'revision')"))
    records = {key: json.loads(payload) for key, payload in db.execute("SELECT key, payload FROM records")}
    return meta["server_id"], int(meta["revision"]), records


def history_target(db, revision, current, records):
    if not 0 <= revision <= current:
        raise ValueError(f"Revision must be between 0 and {current}")
    rows = db.execute("SELECT key, previous FROM history WHERE revision > ? ORDER BY revision DESC, rowid DESC", (revision,))
    return rewind(records, rows)


def backup_records(path, server_id):
    """Records of a backup of this same central DB; another PC's DB would replace every record."""
    with closing(read_only(path)) as db:
        tables = dict(db.execute("SELECT name, type FROM sqlite_master WHERE name IN ('records', 'meta')"))
        owner = db.execute("SELECT value FROM meta WHERE key='server_id'").fetchone() if tables.get("meta") == "table" else None
        if tables.get("records") != "table" or not owner or owner[0] != server_id:
            raise ValueError("Not a backup of this PC's central DB")
        return {key: json.loads(payload) for key, payload in db.execute("SELECT key, payload FROM records")}


def diff_counts(current, target):
    added = sum(1 for key in target if key not in current)
    changed = sum(1 for key in target if key in current and current[key] != target[key])
    deleted = sum(1 for key in current if key not in target)
    return added, changed, deleted


def restore_plan(data, revision=None, backup=None):
    """Compute the restore target without writing anything: (server_id, revision, current, target)."""
    from loop_server import validate
    with closing(read_only(data / "central.db")) as db:
        server_id, current_revision, records = current_state(db)
        target = history_target(db, revision, current_revision, records) if backup is None else backup_records(backup, server_id)
    validate(target)
    return server_id, current_revision, records, target


def show_history(data, limit):
    with closing(read_only(data / "central.db")) as db:
        rows = history(db, limit)
    print("Revision  Time (UTC)                        Changes  Deletions")
    for revision, stamp, changes, deletions in rows:
        print(f"{revision:>8}  {stamp:<32}  {changes:>7}  {deletions:>9}")
    if not rows:
        print("No history yet.")


def restore_records(data, port, revision=None, backup=None, apply=False, expect_revision=None):
    """Preview by default. --apply saves only the previewed revision: backup online, then a new forward revision."""
    server_id, current_revision, current, target = restore_plan(data, revision, backup)
    added, changed, deleted = diff_counts(current, target)
    print("Current revision:", current_revision)
    print("Target:", f"revision {revision}" if backup is None else f"backup {Path(backup).name}")
    print(f"Changes: add {added}, change {changed}, delete {deleted}")
    if not added + changed + deleted:
        print("Already matches the target. Nothing to restore.")
        return None
    if not apply:
        print(f"Preview only. Re-run with --apply --expect-revision {current_revision} to save this as a new revision.")
        return None
    if expect_revision != current_revision:
        # The counts above may differ from the preview the user approved; never apply an unseen plan.
        raise SystemExit(f"PC records are at revision {current_revision}, not the previewed {expect_revision}. "
                         "Nothing was saved; review the counts above and run with the new --expect-revision.")
    from loop_server import Store
    # SQLite's online backup API gives a consistent copy while the server is running.
    # A pre-restore backup is never rotated away by later server starts.
    copy_folder = os.environ.get("LOOP_BACKUP_COPY")
    print("Backup:", Store(data / "central.db").backup("pre-restore", copy_to=Path(copy_folder) if copy_folder else None))
    body = dict(request_id=str(uuid.uuid4()), server_id=server_id, base_revision=current_revision,
                records=target, confirm_bulk_delete=True)
    try:
        result = client(data, port)("/v1/commit", body)
    except urllib.error.HTTPError as error:
        try:
            code = json.loads(error.read(8192) or b"{}").get("error", error.code)
        except ValueError:
            code = error.code
        raise SystemExit(f"Restore was not saved ({code}). PC records changed or the server is outdated; run the preview again.") from None
    except urllib.error.URLError:
        raise SystemExit("Restore was not saved: start the PC server first, then run the preview again.") from None
    print("Saved revision:", result["revision"])
    return result


def entry_timestamp(value):
    try:
        day = datetime.strptime(value, "%Y-%m-%d").replace(tzinfo=timezone.utc)
    except ValueError:
        raise argparse.ArgumentTypeError("expected a valid date (YYYY-MM-DD)") from None
    stamp = int(day.timestamp() * 1000)
    # Keep the inclusive UTC limits in sync with loop_server.py.
    if not -2_208_988_800_000 <= stamp <= 7_258_118_400_000:
        raise argparse.ArgumentTypeError("date must be between 1900-01-01 and 2200-01-01 (YYYY-MM-DD)")
    return stamp


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, default=Path(__file__).resolve().parent / "data")
    parser.add_argument("--port", type=int, default=8765)
    sub = parser.add_subparsers(dest="action", required=True)
    sub.add_parser("list")
    rename = sub.add_parser("rename"); rename.add_argument("uuid"); rename.add_argument("name")
    entry = sub.add_parser("entry"); entry.add_argument("uuid"); entry.add_argument("date", type=entry_timestamp, help="YYYY-MM-DD")
    entry.add_argument("value", type=int, help="yes/no: -1 unknown, 0 no, 2 done, 3 skip; numerical: amount * 1000")
    entry.add_argument("--notes", help="replace notes (empty to clear, omit to keep unless deleting with -1)")
    log = sub.add_parser("history", help="list recent revisions with change and deletion counts (read-only)")
    log.add_argument("--limit", type=int, default=20)
    restore = sub.add_parser("restore", help="preview or apply a restore as a new revision")
    source = restore.add_mutually_exclusive_group(required=True)
    source.add_argument("--revision", type=int, help="state right after this revision")
    source.add_argument("--backup", type=Path, help="central DB backup file")
    restore.add_argument("--apply", action="store_true", help="back up, then save through the API")
    restore.add_argument("--expect-revision", type=int, help="current revision shown by the preview (required with --apply)")
    args = parser.parse_args()
    if args.action == "history":
        if args.limit < 1:
            parser.error("--limit must be at least 1")
        show_history(args.data, args.limit)
        return
    if args.action == "restore":
        if args.apply and args.expect_revision is None:
            parser.error("--apply needs --expect-revision with the revision shown by the preview")
        try:
            restore_records(args.data, args.port, args.revision, args.backup, args.apply, args.expect_revision)
        except (ValueError, FileNotFoundError, sqlite3.Error) as error:
            parser.error(str(error))
        return
    call = client(args.data, args.port)
    snapshot = call("/v1/snapshot")
    if args.action == "list":
        for key, value in snapshot["records"].items():
            if key.startswith("habit:"):
                print(key[6:], value["name"], value["category"])
        print("Revision:", snapshot["revision"])
        return
    habit_key = "habit:" + args.uuid
    if habit_key not in snapshot["records"]:
        parser.error("Habit not found")
    if args.action == "rename":
        snapshot["records"][habit_key]["name"] = args.name
    elif args.action == "entry":
        if snapshot["records"][habit_key]["type"] == 0 and args.value not in (-1, 0, 2, 3):
            entry.error("value for a yes/no habit must be -1, 0, 2, or 3")
        if not -1 <= args.value <= 2_147_483_647:
            entry.error("value for a numerical habit must be in the range -1 to 2147483647 "
                        "(amount * 1000, or -1 without notes to delete)")
        key = f"entry:{args.uuid}:{args.date}"
        if args.value == -1 and not args.notes:
            snapshot["records"].pop(key, None)
        else:
            notes = args.notes if args.notes is not None else snapshot["records"].get(key, {}).get("notes", "")
            snapshot["records"][key] = dict(value=args.value, notes=notes)
    try:
        result = call("/v1/commit", dict(request_id=str(uuid.uuid4()), server_id=snapshot["server_id"],
                                       base_revision=snapshot["revision"], records=snapshot["records"]))
    except urllib.error.HTTPError as error:
        if error.code == 409:
            try:
                payload = json.loads(error.read(8192))
            except ValueError:
                payload = None
            if isinstance(payload, dict) and payload.get("error") == "revision_changed":
                raise SystemExit("Change was not saved because PC records changed. "
                                 "Run list to check the latest PC records before trying again.") from None
        raise
    print("Saved revision:", result["revision"])


if __name__ == "__main__":
    main()
