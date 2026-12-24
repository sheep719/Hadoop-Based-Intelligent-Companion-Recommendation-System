#!/usr/bin/env bash
# HDFS and WordCount smoke test on a running cluster.
# Usage (on master, as hadoop user):
#   curl -O http://192.168.88.1:8000/smoke-test.sh && bash smoke-test.sh
set -euo pipefail

echo ">>> HDFS basic operations..."
mkdir -p /home/hadoop/test /home/hadoop/download
printf 'Hello Hadoop! Hello HDFS! Hello Big Data!\nHadoop is a distributed computing framework.\n' > /home/hadoop/test/hello.txt
hdfs dfs -mkdir -p /input
hdfs dfs -rm -f /input/hello.txt >/dev/null 2>&1 || true
hdfs dfs -put -f /home/hadoop/test/hello.txt /input/
echo "--- cat /input/hello.txt ---"
hdfs dfs -cat /input/hello.txt

echo ">>> fsck (replication=2 across node1/node2)..."
hdfs fsck /input/hello.txt -files -blocks -locations 2>/dev/null | grep -E 'Status:|Total size:|Num blocks:|Replicated|len=' || true

hdfs dfs -get -f /input/hello.txt /home/hadoop/download/
diff /home/hadoop/test/hello.txt /home/hadoop/download/hello.txt && echo "DOWNLOAD OK (content identical)"
hdfs dfs -rm -r -f /input >/dev/null

echo ">>> WordCount on YARN..."
mkdir -p /home/hadoop/wordcount
printf 'hello hadoop hello java hadoop mapreduce hello world\n' > /home/hadoop/wordcount/input.txt
hdfs dfs -mkdir -p /wordcount/input
hdfs dfs -put -f /home/hadoop/wordcount/input.txt /wordcount/input/
hdfs dfs -rm -r -f /wordcount/output >/dev/null 2>&1 || true

hadoop jar "${HADOOP_HOME}/share/hadoop/mapreduce/hadoop-mapreduce-examples-3.5.0.jar" \
  wordcount /wordcount/input /wordcount/output

echo "=== WORDCOUNT RESULT ==="
hdfs dfs -cat /wordcount/output/part-r-00000
echo "=== SMOKE PASS ==="
