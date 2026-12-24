#!/usr/bin/env bash
# Query Top-N recommendations for one user from the HDFS recommend partition.
# Usage: query_recommend.sh --user <uid> --dt <yyyy-MM-dd> [-n 5] [--format table|json]
# Exit codes: 0 success, 2 argument error, 3 data not found, 4 job/runtime failure.
set -euo pipefail

USER_ID=""
DT=""
TOP_N=5
FORMAT="table"

usage() {
  echo "Usage: $0 --user <uid> --dt <yyyy-MM-dd> [-n 5] [--format table|json]" >&2
  exit 2
}

while [ $# -gt 0 ]; do
  case "$1" in
    --user)   [ $# -ge 2 ] || usage; USER_ID="$2"; shift 2 ;;
    --dt)     [ $# -ge 2 ] || usage; DT="$2"; shift 2 ;;
    -n)       [ $# -ge 2 ] || usage; TOP_N="$2"; shift 2 ;;
    --format) [ $# -ge 2 ] || usage; FORMAT="$2"; shift 2 ;;
    *) usage ;;
  esac
done

[ -n "$USER_ID" ] && [[ "$DT" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || usage
[[ "$TOP_N" =~ ^[0-9]+$ ]] && [ "$TOP_N" -gt 0 ] || usage
case "$FORMAT" in table|json) ;; *) usage ;; esac

REC_DIR="/companion/recommend/dt=$DT"
if ! hdfs dfs -test -d "$REC_DIR"; then
  echo "[ERROR] recommend partition not found: $REC_DIR" >&2
  exit 3
fi

ROWS=$(hdfs dfs -cat "$REC_DIR/part-*" 2>/dev/null | awk -F '\t' -v u="$USER_ID" '$1 == u') || {
  echo "[ERROR] failed to read recommend partition: $REC_DIR" >&2
  exit 4
}

if [ -z "$ROWS" ]; then
  echo "[ERROR] no recommendations for user: $USER_ID (dt=$DT)" >&2
  exit 3
fi

if [ "$FORMAT" = "json" ]; then
  # Consume the full stream: head would close the pipe early and trip pipefail.
  printf '%s\n' "$ROWS" | awk -v n="$TOP_N" 'NR <= n' | python3 -c '
import json, sys
items = []
for raw in sys.stdin:
    c = raw.rstrip("\n").split("\t", -1)
    if len(c) != 7:
        sys.exit(4)
    items.append({
        "user_id": c[0],
        "content_id": c[1],
        "score": float(c[2]),
        "rank": int(c[3]),
        "recall_source": c[4],
        "dt": c[5],
        "generated_at": c[6],
    })
print(json.dumps(items, ensure_ascii=False, indent=2))
'
  exit $?
fi

printf '%s\n' "$ROWS" | sort -t $'\t' -k4,4n | awk -v n="$TOP_N" 'NR <= n' | python3 -c '
import sys
print("rank  content_id  score   source       dt")
print("----  ----------  ------  -----------  ----------")
for raw in sys.stdin:
    c = raw.rstrip("\n").split("\t", -1)
    if len(c) != 7:
        sys.exit(4)
    print(f"{c[3]:<4}  {c[1]:<10}  {c[2]:<6}  {c[4]:<11}  {c[5]}")
'
