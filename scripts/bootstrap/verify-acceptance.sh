#!/usr/bin/env bash
# Full-chain acceptance check on master (read-only unless --rerun is passed).
# Usage: verify-acceptance.sh [yyyy-MM-dd] [--rerun]
# --rerun additionally reruns run-pipeline.sh and compares the recommend partition md5.
set -euo pipefail

DT=""
RERUN=0
for arg in "$@"; do
  case "$arg" in
    --rerun) RERUN=1 ;;
    *) [ -z "$DT" ] && DT="$arg" ;;
  esac
done
DT="${DT:-2026-12-16}"
if [[ ! "$DT" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]]; then
  echo "Usage: $0 [yyyy-MM-dd] [--rerun]" >&2
  exit 2
fi

ROOT="/companion"
SCRIPTS=/home/hadoop/scripts
BIN=/home/hadoop/bin
FAILED=0

check_eq() {
  local label="$1" actual="$2" expected="$3"
  if [ "$actual" = "$expected" ]; then
    echo "[PASS] $label: $actual"
  else
    echo "[FAIL] $label: actual=$actual expected=$expected" >&2
    FAILED=$((FAILED + 1))
  fi
}

check_contains() {
  local label="$1" haystack="$2" needle="$3"
  if printf '%s\n' "$haystack" | grep -qF "$needle"; then
    echo "[PASS] $label"
  else
    echo "[FAIL] $label (missing: $needle)" >&2
    FAILED=$((FAILED + 1))
  fi
}

manifest_value() {
  local v
  v=$(hdfs dfs -cat "$ROOT/_meta/_MANIFEST.json" | tr -d ' \n' \
    | sed -E "s/.*\"$1\":([0-9]+).*/\1/")
  if [[ ! "$v" =~ ^[0-9]+$ ]]; then
    echo "[ERROR] manifest field missing or non-numeric: $1" >&2
    return 1
  fi
  printf '%s' "$v"
}

echo "=== [1/4] Cluster layer ==="
# jps only lists local JVMs; aggregate across all three nodes over passwordless SSH.
JPS=$(for h in master node1 node2; do
        ssh -o BatchMode=yes -o StrictHostKeyChecking=no "$h" jps 2>/dev/null | awk '{print $2}'
      done | sort | uniq -c)
for role in NameNode ResourceManager SecondaryNameNode; do
  COUNT=$(printf '%s\n' "$JPS" | awk -v r="$role" '$2 == r {print $1}')
  check_eq "jps $role (3 nodes)" "${COUNT:-0}" "1"
done
for role in DataNode NodeManager; do
  COUNT=$(printf '%s\n' "$JPS" | awk -v r="$role" '$2 == r {print $1}')
  check_eq "jps $role (3 nodes)" "${COUNT:-0}" "2"
done
LIVE=$(hdfs dfsadmin -report 2>/dev/null | awk '
  match($0, /Live datanodes \([0-9]+\)/) {
    s = substr($0, RSTART, RLENGTH); gsub(/[^0-9]/, "", s); print s
  }')
check_eq "Live datanodes" "${LIVE:-0}" "2"
# Hadoop Web UIs redirect "/" to their status page; follow redirects.
for port in 9870 8088; do
  CODE=$(curl --noproxy '*' -sL -o /dev/null -w '%{http_code}' "http://master:${port}/" || true)
  check_eq "Web UI :$port" "$CODE" "200"
done

echo "=== [2/4] Data layer ==="
RAW="$ROOT/raw/dt=$DT/events.jsonl"
CLEAN="$ROOT/clean/dt=$DT"
EXPECTED_RAW=$(manifest_value event_count)
EXPECTED_CLEAN=$(manifest_value clean_count)
EXPECTED_INVALID=$(manifest_value injected_dirty_count)
EXPECTED_USERS=$(manifest_value user_count)
EXPECTED_REC=$((EXPECTED_USERS * 5))

RAW_LINES=$(hdfs dfs -cat "$RAW" | wc -l)
CLEAN_LINES=$(hdfs dfs -cat "$CLEAN/part-*" | wc -l)
INVALID_LINES=$(hdfs dfs -cat "$CLEAN/invalid-*" | wc -l)
check_eq "raw rows" "$RAW_LINES" "$EXPECTED_RAW"
check_eq "clean rows" "$CLEAN_LINES" "$EXPECTED_CLEAN"
check_eq "invalid rows" "$INVALID_LINES" "$EXPECTED_INVALID"
REPL=$(hdfs dfs -stat '%r' "$RAW")
check_eq "raw replication" "$REPL" "2"
FSCK_STATUS=$(hdfs fsck "$RAW" -files 2>/dev/null | sed -nE 's/^Status: (.*)/\1/p' | head -1)
check_eq "raw fsck status" "$FSCK_STATUS" "HEALTHY"

echo "=== [3/4] Compute layer ==="
AGG="$ROOT/aggregate/dt=$DT"
PROFILE="$ROOT/profile/dt=$DT"
REC="$ROOT/recommend/dt=$DT"
AGG_LINES=$(hdfs dfs -cat "$AGG/part-*" | wc -l)
PROFILE_LINES=$(hdfs dfs -cat "$PROFILE/part-*" | wc -l)
REC_LINES=$(hdfs dfs -cat "$REC/part-*" | wc -l)
if [ "$AGG_LINES" -gt 0 ]; then echo "[PASS] aggregate groups: $AGG_LINES"; else echo "[FAIL] aggregate empty" >&2; FAILED=$((FAILED + 1)); fi
check_eq "profile users" "$PROFILE_LINES" "$EXPECTED_USERS"
check_eq "recommend rows" "$REC_LINES" "$EXPECTED_REC"

METRICS=$(hdfs dfs -cat "$ROOT/_meta/metrics/metrics.json")
check_contains "metrics quality_gate PASS" "$METRICS" '"quality_gate": "PASS"'
check_contains "metrics violations empty" "$METRICS" '"violations": {}'
check_contains "metrics coverage 1.0" "$METRICS" '"coverage": 1.0'

# Consume the full stream so hdfs dfs -cat does not hit SIGPIPE on early close.
SAMPLE_USER=$(hdfs dfs -cat "$PROFILE/part-*" | awk 'NR == 1 { print $1 }')
if [ -n "$SAMPLE_USER" ]; then
  if bash "$BIN/query_profile.sh" --user "$SAMPLE_USER" --dt "$DT" --format json >/dev/null; then
    echo "[PASS] query_profile.sh json ($SAMPLE_USER)"
  else
    echo "[FAIL] query_profile.sh json ($SAMPLE_USER)" >&2
    FAILED=$((FAILED + 1))
  fi
  if bash "$BIN/query_recommend.sh" --user "$SAMPLE_USER" --dt "$DT" --format json >/dev/null; then
    echo "[PASS] query_recommend.sh json ($SAMPLE_USER)"
  else
    echo "[FAIL] query_recommend.sh json ($SAMPLE_USER)" >&2
    FAILED=$((FAILED + 1))
  fi
  set +e
  bash "$BIN/query_profile.sh" --user "u-nonexistent" --dt "$DT" >/dev/null 2>&1
  MISS_RC=$?
  bash "$BIN/query_profile.sh" --dt "$DT" >/dev/null 2>&1
  BAD_RC=$?
  set -e
  check_eq "query_profile not-found rc" "$MISS_RC" "3"
  check_eq "query_profile bad-args rc" "$BAD_RC" "2"
fi

echo "=== [4/4] Idempotency ==="
if [ "$RERUN" -eq 1 ]; then
  BEFORE=$(hdfs dfs -cat "$REC/part-*" | md5sum | awk '{print $1}')
  echo "[INFO] recommend md5 before rerun: $BEFORE"
  bash "$SCRIPTS/run-pipeline.sh" "$DT" > /home/hadoop/tmp/acceptance-rerun.log
  AFTER=$(hdfs dfs -cat "$REC/part-*" | md5sum | awk '{print $1}')
  echo "[INFO] recommend md5 after  rerun: $AFTER"
  check_eq "rerun recommend md5" "$AFTER" "$BEFORE"
else
  echo "[SKIP] pass --rerun to verify deterministic rerun"
fi

if [ "$FAILED" -eq 0 ]; then
  echo "=== ACCEPTANCE PASS dt=$DT ==="
else
  echo "=== ACCEPTANCE FAIL ($FAILED checks) dt=$DT ===" >&2
  exit 1
fi
