#!/usr/bin/env bash
# Query one user's profile from the HDFS profile partition.
# Usage: query_profile.sh --user <uid> --dt <yyyy-MM-dd> [--format table|json]
# Exit codes: 0 success, 2 argument error, 3 data not found, 4 job/runtime failure.
set -euo pipefail

USER_ID=""
DT=""
FORMAT="table"

usage() {
  echo "Usage: $0 --user <uid> --dt <yyyy-MM-dd> [--format table|json]" >&2
  exit 2
}

while [ $# -gt 0 ]; do
  case "$1" in
    --user)   [ $# -ge 2 ] || usage; USER_ID="$2"; shift 2 ;;
    --dt)     [ $# -ge 2 ] || usage; DT="$2"; shift 2 ;;
    --format) [ $# -ge 2 ] || usage; FORMAT="$2"; shift 2 ;;
    *) usage ;;
  esac
done

[ -n "$USER_ID" ] && [[ "$DT" =~ ^[0-9]{4}-[0-9]{2}-[0-9]{2}$ ]] || usage
case "$FORMAT" in table|json) ;; *) usage ;; esac

PROFILE_DIR="/companion/profile/dt=$DT"
if ! hdfs dfs -test -d "$PROFILE_DIR"; then
  echo "[ERROR] profile partition not found: $PROFILE_DIR" >&2
  exit 3
fi

# Do not exit early inside awk: closing the pipe makes hdfs dfs -cat fail with SIGPIPE
# under pipefail. Read the whole (small) profile partition and keep the first match.
if ! ROW=$(hdfs dfs -cat "$PROFILE_DIR/part-*" 2>/dev/null | awk -F '\t' -v u="$USER_ID" '$1 == u && !found { print; found = 1 }'); then
  echo "[ERROR] failed to read profile partition: $PROFILE_DIR" >&2
  exit 4
fi

if [ -z "$ROW" ]; then
  echo "[ERROR] user not found in profile: $USER_ID (dt=$DT)" >&2
  exit 3
fi

if [ "$FORMAT" = "json" ]; then
  printf '%s\n' "$ROW" | python3 -c '
import json, sys
c = sys.stdin.readline().rstrip("\n").split("\t", -1)
if len(c) != 11:
    sys.exit(4)
print(json.dumps({
    "user_id": c[0],
    "event_count": int(c[1]),
    "last_active_ts": c[2],
    "top_topics": json.loads(c[3]),
    "dominant_emotion": c[4] or None,
    "emotion_dist": json.loads(c[5]),
    "positive_feedback_rate": float(c[6]),
    "preferred_session_len": int(c[7]),
    "preferred_time_bucket": c[8],
    "profile_version": c[9],
    "generated_at": c[10],
}, ensure_ascii=False, indent=2))
'
  exit $?
fi

printf '%s\n' "$ROW" | python3 -c '
import json, sys
c = sys.stdin.readline().rstrip("\n").split("\t", -1)
if len(c) != 11:
    sys.exit(4)
emo = c[4] or "-"
print(f"user_id                : {c[0]}")
print(f"event_count            : {c[1]}")
print(f"last_active_ts         : {c[2]}")
print(f"top_topics             : {c[3]}")
print(f"dominant_emotion       : {emo}")
print(f"emotion_dist           : {c[5]}")
print(f"positive_feedback_rate : {c[6]}")
print(f"preferred_session_len  : {c[7]}")
print(f"preferred_time_bucket  : {c[8]}")
print(f"profile_version        : {c[9]}")
print(f"generated_at           : {c[10]}")
'
