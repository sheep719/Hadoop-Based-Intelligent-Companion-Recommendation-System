#!/usr/bin/env bash
# Write Hadoop 3.5.0 core configs on master, create data dirs, distribute and verify.
# Usage (on master, as hadoop user):
#   curl -O http://192.168.88.1:8000/hadoop-config.sh && bash hadoop-config.sh
set -euo pipefail

HADOOP_DIR="/home/hadoop/app/hadoop"
CONF_DIR="${HADOOP_DIR}/etc/hadoop"

cat > "${CONF_DIR}/core-site.xml" <<'EOF'
<?xml version="1.0" encoding="UTF-8"?>
<?xml-stylesheet type="text/xsl" href="configuration.xsl"?>
<configuration>
    <property>
        <name>fs.defaultFS</name>
        <value>hdfs://master:9000</value>
    </property>
    <property>
        <name>hadoop.tmp.dir</name>
        <value>/home/hadoop/data/tmp</value>
    </property>
</configuration>
EOF

cat > "${CONF_DIR}/hdfs-site.xml" <<'EOF'
<?xml version="1.0" encoding="UTF-8"?>
<?xml-stylesheet type="text/xsl" href="configuration.xsl"?>
<configuration>
    <property>
        <name>dfs.replication</name>
        <value>2</value>
    </property>
    <property>
        <name>dfs.namenode.name.dir</name>
        <value>file:///home/hadoop/data/namenode</value>
    </property>
    <property>
        <name>dfs.datanode.data.dir</name>
        <value>file:///home/hadoop/data/datanode</value>
    </property>
    <property>
        <name>dfs.namenode.secondary.http-address</name>
        <value>node1:9868</value>
    </property>
</configuration>
EOF

cat > "${CONF_DIR}/mapred-site.xml" <<'EOF'
<?xml version="1.0" encoding="UTF-8"?>
<?xml-stylesheet type="text/xsl" href="configuration.xsl"?>
<configuration>
    <property>
        <name>mapreduce.framework.name</name>
        <value>yarn</value>
    </property>
    <property>
        <name>mapreduce.application.classpath</name>
        <value>/home/hadoop/app/hadoop/share/hadoop/mapreduce/*:/home/hadoop/app/hadoop/share/hadoop/mapreduce/lib/*</value>
    </property>
</configuration>
EOF

cat > "${CONF_DIR}/yarn-site.xml" <<'EOF'
<?xml version="1.0" encoding="UTF-8"?>
<?xml-stylesheet type="text/xsl" href="configuration.xsl"?>
<configuration>
    <property>
        <name>yarn.resourcemanager.hostname</name>
        <value>master</value>
    </property>
    <property>
        <name>yarn.nodemanager.aux-services</name>
        <value>mapreduce_shuffle</value>
    </property>
    <property>
        <name>yarn.nodemanager.aux-services.mapreduce_shuffle.class</name>
        <value>org.apache.hadoop.mapred.ShuffleHandler</value>
    </property>
</configuration>
EOF

cat > "${CONF_DIR}/workers" <<'EOF'
node1
node2
EOF

echo ">>> XML syntax check..."
for f in core-site.xml hdfs-site.xml mapred-site.xml yarn-site.xml; do
  python3 -c "import xml.dom.minidom as m; m.parse('${CONF_DIR}/${f}')" || { echo "ERROR: invalid XML $f"; exit 1; }
done
echo "    XML OK (4 files)"

echo ">>> JAVA_HOME in hadoop-env.sh:"
grep '^export JAVA_HOME=' "${CONF_DIR}/hadoop-env.sh"

echo ">>> Creating data directories..."
mkdir -p /home/hadoop/data/tmp /home/hadoop/data/namenode /home/hadoop/logs
for h in node1 node2; do
  ssh "$h" "mkdir -p /home/hadoop/data/tmp /home/hadoop/data/datanode /home/hadoop/logs"
done

echo ">>> Distributing config to node1 / node2..."
for h in node1 node2; do
  scp -rq "${CONF_DIR}" "hadoop@${h}:${HADOOP_DIR}/etc/"
  echo "    $h done"
done

echo ">>> Verifying md5 consistency..."
for f in core-site.xml hdfs-site.xml mapred-site.xml yarn-site.xml workers; do
  vals=""
  for h in master node1 node2; do
    v="$(ssh "$h" "md5sum ${CONF_DIR}/${f} | awk '{print \$1}'")"
    vals="${vals} ${v}"
  done
  uniq="$(printf '%s\n' ${vals} | sort -u | wc -l)"
  if [ "$uniq" = "1" ]; then
    echo "    OK   ${f}:${vals}"
  else
    echo "    FAIL ${f}:${vals}"
    exit 1
  fi
done

echo "=== CONFIG READY ==="
echo "workers: $(tr '\n' ' ' < "${CONF_DIR}/workers")"
echo "classpath: absolute (no \$HADOOP_HOME)"
echo "shuffle: yarn.nodemanager.aux-services.mapreduce_shuffle.class"
