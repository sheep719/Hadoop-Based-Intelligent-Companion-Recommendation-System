#!/usr/bin/env python3
"""Validate generated JSONL events against dictionaries and print reason distribution."""

import argparse
import json
import re
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TS_PATTERN = re.compile(r"^\d{4}-\d{2}-\d{2} \d{2}:\d{2}:\d{2}$")
REQUIRED = ("event_id", "user_id", "session_id", "ts", "event_type", "content_id", "topic")


def check_line(raw, dictionaries, seen_ids):
    try:
        event = json.loads(raw)
    except (ValueError, TypeError):
        return "malformed_json"
    if not isinstance(event, dict):
        return "not_json_object"
    for field in REQUIRED:
        value = event.get(field)
        if value is None or (isinstance(value, str) and not value.strip()):
            return f"missing_{field}"
    if not isinstance(event["ts"], str) or not TS_PATTERN.match(event["ts"]):
        return "invalid_ts"
    for field, allowed in dictionaries.items():
        if field not in event:
            continue
        value = event[field]
        if field == "emotion" and value in (None, ""):
            continue
        if value not in allowed:
            return f"invalid_{field}"
    feedback = event.get("feedback", -1)
    if not isinstance(feedback, int) or isinstance(feedback, bool) or feedback not in (-1, 0, 1):
        return "invalid_feedback"
    duration = event.get("duration_sec", 0)
    if not isinstance(duration, int) or isinstance(duration, bool) or duration < 0:
        return "invalid_duration_sec"
    if event["event_id"] in seen_ids:
        return "duplicate_event_id"
    seen_ids.add(event["event_id"])
    return None


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--input", required=True)
    parser.add_argument("--dict", default=str(ROOT / "conf" / "dictionaries.json"))
    args = parser.parse_args()

    dictionaries = json.loads(Path(args.dict).read_text(encoding="utf-8"))
    seen_ids = set()
    total = valid = invalid = 0
    reasons = Counter()

    with Path(args.input).open("r", encoding="utf-8") as fh:
        for raw in fh:
            line = raw.strip()
            if not line:
                continue
            total += 1
            reason = check_line(line, dictionaries, seen_ids)
            if reason is None:
                valid += 1
            else:
                invalid += 1
                reasons[reason] += 1

    print(f"total={total} valid={valid} invalid={invalid}")
    for reason, count in reasons.most_common():
        print(f"  {reason}: {count}")


if __name__ == "__main__":
    main()
