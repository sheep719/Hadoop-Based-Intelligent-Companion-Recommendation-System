#!/usr/bin/env python3
"""Deterministic companion interaction event generator (JSONL, one event per line).

Reads conf/app.properties and conf/dictionaries.json. Same parameters and seed
always produce byte-identical output.
"""

import argparse
import hashlib
import json
import random
from datetime import datetime, timedelta
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
CODE_VERSION = "1.0.0"


def load_properties(path):
    result = {}
    for raw in Path(path).read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#"):
            continue
        if "=" in line:
            key, value = line.split("=", 1)
            result[key.strip()] = value.strip()
    return result


def make_timestamp(rng, date_str):
    base = datetime.strptime(date_str, "%Y-%m-%d")
    return (base + timedelta(seconds=rng.randint(0, 86399))).strftime("%Y-%m-%d %H:%M:%S")


def inject_dirty(rng, clean_lines, dirty_count):
    """Mutate clean lines into invalid rows: missing field / invalid enum / duplicate id."""
    total_clean = len(clean_lines)
    indices = sorted(rng.sample(range(total_clean), min(dirty_count, total_clean)))
    indices_set = set(indices)
    by_index = {idx: json.loads(clean_lines[idx]) for idx in indices}
    survivor_indices = [i for i in range(total_clean) if i not in indices_set]
    invalid_by_index = {}
    for n, idx in enumerate(indices):
        event = dict(by_index[idx])
        kind = n % 3
        if kind == 0:
            event.pop(rng.choice(["user_id", "content_id", "topic"]), None)
        elif kind == 1:
            choice = rng.randrange(3)
            if choice == 0:
                event["topic"] = "unknown_topic"
            elif choice == 1:
                event["event_type"] = "invalid_type"
            else:
                event["feedback"] = 9
        else:
            # Pick an event_id that survives in the final output so the duplicate is real.
            anchor_idx = rng.choice(survivor_indices) if survivor_indices else idx
            anchor = by_index.get(anchor_idx) or json.loads(clean_lines[anchor_idx])
            event["event_id"] = anchor["event_id"]
        invalid_by_index[idx] = json.dumps(event, ensure_ascii=False, separators=(",", ":"))
    out = []
    for idx in range(total_clean):
        out.append(invalid_by_index.get(idx, clean_lines[idx]))
    return out, len(indices)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--conf", default=str(ROOT / "conf" / "app.properties"))
    args = parser.parse_args()

    cfg = load_properties(args.conf)
    dictionaries = json.loads((ROOT / "conf" / "dictionaries.json").read_text(encoding="utf-8"))
    rng = random.Random(int(cfg["random.seed"]))

    dt = cfg["batch.date"]
    total = int(cfg["event.count"])
    dirty_ratio = float(cfg["dirty.ratio"])
    dirty_target = round(total * dirty_ratio)
    clean_count = total - dirty_target

    user_count = max(1, total // 20)
    users = [f"u-{i:05d}" for i in range(1, user_count + 1)]
    topics = dictionaries["topic"]
    emotions = dictionaries["emotion"]
    event_types = dictionaries["event_type"]
    contents = [(f"c-{i:03d}", topics[(i - 1) % len(topics)]) for i in range(1, 201)]

    clean_lines = []
    for i in range(1, clean_count + 1):
        content_id, topic = rng.choice(contents)
        emotion = rng.choice(emotions) if rng.random() < 0.85 else None
        feedback = rng.choice([1, 0, -1]) if rng.random() < 0.35 else -1
        event_type = rng.choices(event_types, weights=[55, 20, 15, 10])[0]
        if event_type == "feedback" and feedback == -1:
            feedback = rng.choice([1, 0])
        event = {
            "event_id": f"e-{i:06d}",
            "user_id": rng.choice(users),
            "session_id": f"s-{rng.randint(1, user_count * 3):06d}",
            "ts": make_timestamp(rng, dt),
            "event_type": event_type,
            "content_id": content_id,
            "topic": topic,
            "emotion": emotion,
            "feedback": feedback,
            "duration_sec": rng.randint(1, 600) if rng.random() < 0.8 else 0,
        }
        clean_lines.append(json.dumps(event, ensure_ascii=False, separators=(",", ":")))

    lines, dirty_actual = inject_dirty(rng, clean_lines, dirty_target)
    out_dir = ROOT / "data" / "raw" / f"dt={dt}"
    out_dir.mkdir(parents=True, exist_ok=True)
    out_file = out_dir / "events.jsonl"
    content = "\n".join(lines) + "\n"
    out_file.write_bytes(content.encode("utf-8"))

    manifest = {
        "batch_date": dt,
        "event_count": len(lines),
        "clean_count": len(lines) - dirty_actual,
        "injected_dirty_count": dirty_actual,
        "user_count": user_count,
        "content_pool_size": len(contents),
        "parameters": {
            "event.count": total,
            "dirty.ratio": dirty_ratio,
            "random.seed": int(cfg["random.seed"]),
            "batch.date": dt,
        },
        "code_version": CODE_VERSION,
        "sha256": hashlib.sha256(content.encode("utf-8")).hexdigest(),
        "generated_by": "scripts/generate_events.py",
    }
    (out_dir / "_MANIFEST.json").write_text(
        json.dumps(manifest, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"GENERATED {out_file} rows={len(lines)} dirty={dirty_actual} sha256={manifest['sha256']}")


if __name__ == "__main__":
    main()
