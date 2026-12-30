"""Detached v2 history validation. No store, handler or protocol switch."""
from datetime import date
import json
import re

from loop_server import validate

LIMIT = 1024 * 1024
COUNT = r"([0-9]+(?:~[0-9]+)?)"
PRESCRIPTION = re.compile(COUNT + r"(\s*세트\s*×\s*(?:각 다리\s+)?)" + COUNT + r"(\s*회(?:\s*\(.*\))?)", re.ASCII)


def require(condition):
    if not condition:
        raise ValueError("Invalid history exchange")


def number(value):
    require(type(value) is int and 0 <= value <= 2**63 - 1)
    return value


def text(value):
    require(isinstance(value, str))
    return value


def size(value):
    """Wire reference: compact UTF-8, decimal integers and shortest binary64 JSON floats.

    Float exponents outside -4..15 use a signed exponent with at least two digits.
    Integral floats in fixed notation retain .0.
    """
    return len(json.dumps(value, separators=(",", ":"), ensure_ascii=False, allow_nan=False).encode("utf-8"))


def items(obj, key, count):
    values = obj[key]
    require(isinstance(values, list) and len(values) == number(obj[count]))
    return values


def day(value):
    parsed = date.fromisoformat(text(value))
    require(parsed.year >= 1600 and parsed.isoformat() == value)
    return value


def prescription(value):
    match = PRESCRIPTION.fullmatch(text(value))
    if match:
        for count in match.group(1, 3):
            bounds = count.split("~")
            require(0 < int(bounds[0]) <= int(bounds[-1]) <= 2**31 - 1)
        return match.group(2, 4)


def rows(version, active, seen):
    result = {}
    for row in items(version, "rows", "row_count"):
        require(set(row) == {"id", "source", "name", "prescription", "guidance", "rest"})
        key = text(row["id"])
        require(key.strip() and key not in result)
        for field in ("source", "name"):
            text(row[field])
        for field in ("rest", "guidance"):
            if row[field] is not None:
                text(row[field])
        shape = prescription(row["prescription"])
        if key in active:
            old = active[key]
            if row != old:
                require(shape and shape == prescription(old["prescription"]))
                require(row == dict(old, prescription=row["prescription"]))
        else:
            require(key not in seen)
        result[key] = row
    require(not active or result)
    seen.update(result)
    return result


def history(data, description):
    require(size(data) <= LIMIT)
    require(set(data) == {"format", "versions", "version_count", "checks", "check_count"})
    require(number(data["format"]) == 2)
    versions = items(data, "versions", "version_count")
    require(versions)
    parent = start = None
    index, active, seen = {}, {}, set()
    for i, v in enumerate(versions):
        require(set(v) == {"id", "parent", "from", "weekdays", "description", "intro", "sections",
                           "section_count", "rows", "row_count"})
        key = text(v["id"])
        require(key.strip() and key not in index and v["parent"] == parent)
        require(v["from"] is None if i == 0 else day(v["from"]) >= (start or ""))
        require(re.fullmatch("[01]{7}", text(v["weekdays"])) and v["description"] == description)
        text(v["intro"])
        for section in items(v, "sections", "section_count"):
            require(set(section) == {"title", "body"})
            text(section["title"])
            text(section["body"])
        active = rows(v, active, seen)
        index[key] = (i, active)
        parent, start = key, v["from"]

    checks = {}
    for check in items(data, "checks", "check_count"):
        require(set(check) == {"day", "exercise", "version", "checked"})
        i, members = index[check["version"]]
        when, exercise = day(check["day"]), check["exercise"]
        require(exercise in members and (versions[i]["from"] or "") <= when)
        require(i + 1 == len(versions) or when <= versions[i + 1]["from"])
        require(type(check["checked"]) is bool and (when, exercise) not in checks)
        checks[when, exercise] = check
    return versions, checks


def identity(frame, server):
    require(text(server).strip() and frame["server_id"] == server and number(frame["protocol"]) == 2)


def histories(frame, server):
    identity(frame, server)
    require(size(frame) <= 16 * LIMIT)
    records = frame["records"]
    require(isinstance(records, dict) and len(records) <= 100_000)
    validate({k: v for k, v in records.items() if not k.startswith("history:")})
    result = {}
    for key, data in records.items():
        if key.startswith("history:"):
            uid = key[8:]
            require(re.fullmatch("[0-9a-fA-F]{32}", uid))
            result[uid] = history(data, records["habit:" + uid]["description"])
    require(number(frame["history_count"]) == len(result))
    return result


def extension(base, current):
    for uid, (versions, checks) in base.items():
        chain, refs = current[uid]
        require(chain[:len(versions)] == versions and checks.keys() <= refs.keys())


def compatible(server, capabilities, base, pending=None):
    """Check the complete v2 request before any replay."""
    try:
        identity(capabilities, server)
        require(number(capabilities["history_format"]) == 2)
        before = histories(base, server)
        revision = number(base["revision"])
        if pending is not None:
            require(set(pending) == {"server_id", "protocol", "request_id", "base_revision", "records", "history_count"})
            request = text(pending["request_id"])
            require(request.strip() and len(request) <= 80 and number(pending["base_revision"]) == revision)
            extension(before, histories(pending, server))
        return True
    except (KeyError, ValueError, TypeError, AttributeError, RecursionError, OverflowError):
        return False


def verify(server, capabilities, base, reply, pending=None, local=None):
    """Return detached records only on success. None never permits a downgrade or deletion."""
    try:
        require(compatible(server, capabilities, base, pending))
        before = histories(base, server)
        revision = number(base["revision"])
        remote = histories(reply, server)
        require(number(reply["revision"]) >= revision)
        require(reply["revision"] != revision or remote == before)
        extension(before, remote)
        if pending is not None:
            require(reply["request_id"] == pending["request_id"] and pending["records"] == reply["records"])
        if local is not None:
            current = histories(local, server)
            extension(before, current)
            for key in current.keys() | remote.keys():
                require(current.get(key) == before.get(key) or remote.get(key) == before.get(key)
                        or current.get(key) == remote.get(key))
                # A first history still depends on a parent that may have been deleted on the other side.
                if key not in before:
                    parent = "habit:" + key
                    other = reply if key in current else local
                    if parent in base["records"] or parent in other["records"]:
                        versions, _ = current.get(key) or remote[key]
                        require(other["records"][parent]["description"] == versions[0]["description"])
        return json.loads(json.dumps(reply["records"], ensure_ascii=False))
    except (KeyError, ValueError, TypeError, AttributeError, RecursionError, OverflowError):
        return None
