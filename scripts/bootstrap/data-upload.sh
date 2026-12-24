#!/usr/bin/env bash
# Download generated dataset from host HTTP service and upload to HDFS.
# Usage (on master, as hadoop user):
#   curl -O http://192.168.88.1:8000/data-upload.sh && bash data-upload.sh
set -euo pipefail

DT=2026-12-16
HOST=http://192.168.88.1:8002

mkdir -p "/home/hadoop/companion/raw/dt=${DT}" /home/hadoop/companion/_meta
cd "/home/hadoop/companion/raw/dt=${DT}"
curl -fO "${HOST}/data/raw/dt=${DT}/events.jsonl"
cd /home/hadoop/companion/_meta
curl -fO "${HOST}/data/raw/dt=${DT}/_MANIFEST.json"
curl -fO "${HOST}/conf/dictionaries.json"

echo ">>> Uploading to HDFS..."
hdfs dfs -mkdir -p "/companion/raw/dt=${DT}" /companion/_meta
hdfs dfs -put -f "/home/hadoop/companion/raw/dt=${DT}/events.jsonl" "/companion/raw/dt=${DT}/"
hdfs dfs -put -f /home/hadoop/companion/_meta/_MANIFEST.json /companion/_meta/
hdfs dfs -put -f /home/hadoop/companion/_meta/dictionaries.json /companion/_meta/

echo "=== HDFS VERIFY ==="
echo -n "line count: "
hdfs dfs -cat "/companion/raw/dt=${DT}/events.jsonl" | wc -l
hdfs fsck "/companion/raw/dt=${DT}/events.jsonl" -files -blocks -locations 2>/dev/null | grep -E 'Status:|Replicated|len=' || true
echo "=== DATA UPLOAD DONE ==="
