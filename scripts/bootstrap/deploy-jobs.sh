#!/usr/bin/env bash
# Deploy MapReduce jars and configuration to master, then sync dictionaries
# and app.properties to HDFS /companion/_meta/.
set -euo pipefail

BASE="${DEPLOY_BASE:-http://192.168.88.1:8002}"
JOBS_DIR=/home/hadoop/jobs
CONF_DIR=/home/hadoop/conf
SCRIPT_DIR=/home/hadoop/scripts
BIN_DIR=/home/hadoop/bin

mkdir -p "$JOBS_DIR" "$CONF_DIR" "$SCRIPT_DIR" "$BIN_DIR"

for m in clean aggregate profile recommend; do
  jar="companion-${m}-1.0.0-SNAPSHOT.jar"
  echo ">>> Downloading $jar"
  curl -fSL --retry 3 -o "$JOBS_DIR/$jar" "$BASE/jobs/$m/target/$jar"
  test -s "$JOBS_DIR/$jar"
done

echo ">>> Downloading configuration and runner scripts"
curl -fSL --retry 3 -o "$CONF_DIR/app.properties" "$BASE/conf/app.properties"
curl -fSL --retry 3 -o "$CONF_DIR/dictionaries.json" "$BASE/conf/dictionaries.json"
curl -fSL --retry 3 -o "$SCRIPT_DIR/run-pipeline.sh" "$BASE/scripts/bootstrap/run-pipeline.sh"
curl -fSL --retry 3 -o "$SCRIPT_DIR/evaluate_recommend.py" "$BASE/scripts/evaluate_recommend.py"
curl -fSL --retry 3 -o "$SCRIPT_DIR/verify-acceptance.sh" "$BASE/scripts/bootstrap/verify-acceptance.sh"
for q in query_profile.sh query_recommend.sh; do
  curl -fSL --retry 3 -o "$BIN_DIR/$q" "$BASE/bin/$q"
done
chmod +x "$SCRIPT_DIR"/*.sh "$BIN_DIR"/*.sh

echo ">>> Syncing metadata to HDFS"
hdfs dfs -mkdir -p /companion/_meta /companion/_meta/metrics
hdfs dfs -put -f "$CONF_DIR/dictionaries.json" /companion/_meta/dictionaries.json
hdfs dfs -put -f "$CONF_DIR/app.properties" /companion/_meta/app.properties

echo "=== DEPLOY DONE ==="
md5sum "$JOBS_DIR"/*.jar "$CONF_DIR"/*.properties "$CONF_DIR"/*.json
