#!/usr/bin/env python3
"""Quality metrics for the offline companion recommendation pipeline.

Reads local copies of clean/profile/recommend TSV partitions exported from HDFS
and writes a JSON metrics report. No external dependencies.
"""

import argparse
import json
from collections import Counter, defaultdict
from datetime import datetime
from pathlib import Path


def read_tsv(path):
    with Path(path).open("r", encoding="utf-8") as fh:
        for raw in fh:
            line = raw.rstrip("\n")
            if line:
                yield line.split("\t", -1)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--clean", required=True)
    parser.add_argument("--profile", required=True)
    parser.add_argument("--recommend", required=True)
    parser.add_argument("--dt", required=True)
    parser.add_argument("--out", required=True)
    args = parser.parse_args()

    content_topic = {}
    consumed = defaultdict(set)
    for c in read_tsv(args.clean):
        if len(c) != 10:
            continue
        _, user_id, _, _, _, content_id, topic, _, _, _ = c
        content_topic[content_id] = topic
        consumed[user_id].add(content_id)

    profiles = {}
    for c in read_tsv(args.profile):
        if len(c) != 11:
            continue
        user_id, _, _, top_topics_json, _, _, _, _, _, _, _ = c
        topics = json.loads(top_topics_json)
        top_topic = max(topics, key=topics.get) if topics else ""
        profiles[user_id] = top_topic

    seen_per_user = defaultdict(set)
    ranks_per_user = defaultdict(list)
    sources = Counter()
    scores = []
    violations = Counter()
    topic_hits = 0
    topic_total = 0
    recommended_users = set()
    recommend_rows = 0

    for c in read_tsv(args.recommend):
        if len(c) != 7:
            violations["malformed_row"] += 1
            continue
        user_id, content_id, score_s, rank_s, source, _, _ = c
        recommend_rows += 1
        recommended_users.add(user_id)
        score = float(score_s)
        rank = int(rank_s)
        scores.append(score)
        sources[source] += 1
        ranks_per_user[user_id].append((rank, score))
        if content_id in seen_per_user[user_id]:
            violations["duplicate_recommend"] += 1
        seen_per_user[user_id].add(content_id)
        if content_id in consumed.get(user_id, set()):
            violations["consumed_leak"] += 1
        if user_id not in profiles:
            violations["unknown_user"] += 1
        else:
            topic_total += 1
            if content_topic.get(content_id) == profiles[user_id]:
                topic_hits += 1

    for user_id, rows in ranks_per_user.items():
        expected = sorted(range(1, len(rows) + 1))
        actual = sorted(r for r, _ in rows)
        if actual != expected:
            violations["rank_gap"] += 1
        ordered = sorted(rows, key=lambda x: x[0])
        for i in range(1, len(ordered)):
            if ordered[i - 1][1] < ordered[i][1] - 1e-9:
                violations["score_order"] += 1
                break

    metrics = {
        "batch_date": args.dt,
        "generated_at": datetime.now().strftime("%Y-%m-%d %H:%M:%S"),
        "profile_users": len(profiles),
        "recommended_users": len(recommended_users),
        "coverage": round(len(recommended_users) / len(profiles), 4) if profiles else 0.0,
        "recommend_rows": recommend_rows,
        "avg_recall_per_user": round(recommend_rows / len(recommended_users), 4)
        if recommended_users else 0.0,
        "avg_score": round(sum(scores) / len(scores), 4) if scores else 0.0,
        "topic_preference_hit_rate": round(topic_hits / topic_total, 4) if topic_total else 0.0,
        "recall_source_dist": dict(sorted(sources.items())),
        "violations": dict(sorted(violations.items())),
        "quality_gate": "PASS" if not violations else "FAIL",
    }
    Path(args.out).parent.mkdir(parents=True, exist_ok=True)
    Path(args.out).write_text(json.dumps(metrics, ensure_ascii=False, indent=2) + "\n",
                              encoding="utf-8")
    print(json.dumps(metrics, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
