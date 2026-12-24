#!/usr/bin/env bash
# Run the full M3-M5 offline chain on master with quality gates and metrics export.
# Usage: bash /home/hadoop/scripts/run-pipeline.sh [yyyy-MM-dd]
set -euo pipefail

DT="${1:-2026-12-16}"
JOBS=/home/hadoop/jobs
RAW="/companion/raw/dt=$DT/events.jsonl"
CLEAN="/companion/clean/dt=$DT"
AGG="/companion/aggregate/dt=$DT"
PROFILE="/companion/profile/dt=$DT"
REC="/companion/recommend/dt=$DT"
TMP="/companion/_tmp/dt=$DT"
EVAL_DIR=/home/hadoop/tmp/eval

manifest_value() {
  hdfs dfs -cat /companion/_meta/_MANIFEST.json | tr -d ' \n' | sed -E "s/.*\"$1\":([0-9]+).*/\1/"
}

EXPECTED_CLEAN=$(manifest_value clean_count)
EXPECTED_INVALID=$(manifest_value injected_dirty_count)
EXPECTED_USERS=$(manifest_value user_count)
EXPECTED_REC=$((EXPECTED_USERS * 5))

assert_lines() {
  local label="$1" actual="$2" expected="$3"
  echo "[ASSERT] $label: actual=$actual expected=$expected"
  if [ "$actual" != "$expected" ]; then
    echo "[FAIL] $label mismatch" >&2
    exit 2
  fi
}

echo ">>> Resetting outputs for dt=$DT (idempotent rerun)"
for p in "$CLEAN" "$AGG" "$PROFILE" "$REC" "$TMP"; do
  hdfs dfs -rm -r -f "$p"
done

echo ">>> 1/4 CleanJob"
hadoop jar "$JOBS/companion-clean-1.0.0-SNAPSHOT.jar" com.companion.clean.CleanJob "$RAW" "$CLEAN"
CLEAN_LINES=$(hdfs dfs -cat "$CLEAN/part-*" | wc -l)
INVALID_LINES=$(hdfs dfs -cat "$CLEAN/invalid/part-*" | wc -l)
assert_lines "clean_rows" "$CLEAN_LINES" "$EXPECTED_CLEAN"
assert_lines "invalid_rows" "$INVALID_LINES" "$EXPECTED_INVALID"

echo ">>> 2/4 AggregateJob"
hadoop jar "$JOBS/companion-aggregate-1.0.0-SNAPSHOT.jar" com.companion.aggregate.AggregateJob \
  "$CLEAN/part-*" "$AGG"

echo ">>> 3/4 ProfileJob"
hadoop jar "$JOBS/companion-profile-1.0.0-SNAPSHOT.jar" com.companion.profile.ProfileJob \
  "$AGG" "$PROFILE"
PROFILE_LINES=$(hdfs dfs -cat "$PROFILE/part-*" | wc -l)
assert_lines "profile_users" "$PROFILE_LINES" "$EXPECTED_USERS"

echo ">>> 4/4 RecommendJob (5 internal MapReduce stages)"
hadoop jar "$JOBS/companion-recommend-1.0.0-SNAPSHOT.jar" com.companion.recommend.RecommendJob \
  "$CLEAN/part-*" "$AGG" "$PROFILE" "$REC"
REC_LINES=$(hdfs dfs -cat "$REC/part-*" | wc -l)
assert_lines "recommend_rows" "$REC_LINES" "$EXPECTED_REC"

echo ">>> Evaluating quality metrics"
rm -rf "$EVAL_DIR"
mkdir -p "$EVAL_DIR"
hdfs dfs -cat "$CLEAN/part-*" > "$EVAL_DIR/clean.tsv"
hdfs dfs -cat "$PROFILE/part-*" > "$EVAL_DIR/profile.tsv"
hdfs dfs -cat "$REC/part-*" > "$EVAL_DIR/recommend.tsv"
python3 /home/hadoop/scripts/evaluate_recommend.py \
  --clean "$EVAL_DIR/clean.tsv" \
  --profile "$EVAL_DIR/profile.tsv" \
  --recommend "$EVAL_DIR/recommend.tsv" \
  --dt "$DT" \
  --out "$EVAL_DIR/metrics.json"
hdfs dfs -put -f "$EVAL_DIR/metrics.json" /companion/_meta/metrics/metrics.json

echo "=== PIPELINE DONE dt=$DT ==="
cat "$EVAL_DIR/metrics.json"
