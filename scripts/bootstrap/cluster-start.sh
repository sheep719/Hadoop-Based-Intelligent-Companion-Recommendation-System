#!/usr/bin/env bash
# Start HDFS + YARN and verify process layout on all three nodes.
# Usage (on master, as hadoop user):
#   curl -O http://192.168.88.1:8000/cluster-start.sh && bash cluster-start.sh
set -euo pipefail

echo ">>> Starting HDFS..."
start-dfs.sh
echo ">>> Starting YARN..."
start-yarn.sh
sleep 6

echo "=== JPS ==="
for h in master node1 node2; do
  echo "--- $h ---"
  ssh "$h" "source /home/hadoop/.bashrc; jps" | grep -v '^$' || true
done

echo "=== HDFS REPORT ==="
hdfs dfsadmin -report 2>/dev/null | grep -E 'Safe mode is|Live datanodes|Datanodes available|NameNode' || true

echo "=== LISTEN PORTS (master) ==="
ss -lntp 2>/dev/null | grep -E ':(9870|8088)\b' || true

echo "=== CLUSTER ID ==="
grep '^clusterID=' /home/hadoop/data/namenode/current/VERSION || true

echo "=== CLUSTER UP ==="
