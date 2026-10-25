"""Manage personal records through the authenticated local API, keeping sync history."""
import argparse
from datetime import datetime, timezone
import json
from pathlib import Path
import ssl
import urllib.request
import uuid


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--data", type=Path, default=Path(__file__).resolve().parent / "data")
    parser.add_argument("--port", type=int, default=8765)
    sub = parser.add_subparsers(dest="action", required=True)
    sub.add_parser("list")
    rename = sub.add_parser("rename"); rename.add_argument("uuid"); rename.add_argument("name")
    entry = sub.add_parser("entry"); entry.add_argument("uuid"); entry.add_argument("date", help="YYYY-MM-DD")
    entry.add_argument("value", type=int, help="yes/no: -1 unknown, 0 no, 2 done, 3 skip; numerical: amount * 1000")
    entry.add_argument("--notes", default="")
    args = parser.parse_args()
    token = (args.data / "token.txt").read_text().strip()
    context = ssl.create_default_context(cafile=str(args.data / "server.crt"))

    def call(path, body=None):
        request = urllib.request.Request(f"https://127.0.0.1:{args.port}{path}",
            data=json.dumps(body, ensure_ascii=False).encode() if body is not None else None,
            headers={"Authorization": "Bearer " + token, "Content-Type": "application/json"})
        with urllib.request.urlopen(request, context=context, timeout=15) as response:
            return json.load(response)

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
        stamp = int(datetime.strptime(args.date, "%Y-%m-%d").replace(tzinfo=timezone.utc).timestamp() * 1000)
        key = f"entry:{args.uuid}:{stamp}"
        if args.value == -1 and not args.notes:
            snapshot["records"].pop(key, None)
        else:
            snapshot["records"][key] = dict(value=args.value, notes=args.notes)
    result = call("/v1/commit", dict(request_id=str(uuid.uuid4()), server_id=snapshot["server_id"],
                                   base_revision=snapshot["revision"], records=snapshot["records"]))
    print("Saved revision:", result["revision"])


if __name__ == "__main__":
    main()
