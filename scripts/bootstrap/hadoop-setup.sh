#!/usr/bin/env bash
# Install Hadoop 3.5.0 on master and distribute to node1/node2.
# Usage (on master, as hadoop user):
#   curl -O http://192.168.88.1:8000/hadoop-setup.sh && bash hadoop-setup.sh
set -euo pipefail

TGZ="hadoop-3.5.0.tar.gz"
URL="http://192.168.88.1:8001/${TGZ}"
EXPECTED_SIZE=581280703
APP_DIR="/home/hadoop/app"
HADOOP_DIR="${APP_DIR}/hadoop"

cd /home/hadoop

if [ ! -f "$TGZ" ] || [ "$(stat -c %s "$TGZ")" != "$EXPECTED_SIZE" ]; then
  echo ">>> Downloading Hadoop 3.5.0 from host HTTP service..."
  curl -O "$URL"
fi

ACTUAL="$(stat -c %s "$TGZ")"
[ "$ACTUAL" = "$EXPECTED_SIZE" ] || { echo "ERROR: size mismatch ($ACTUAL != $EXPECTED_SIZE)"; exit 1; }
tar -tzf "$TGZ" >/dev/null || { echo "ERROR: corrupt archive"; exit 1; }
echo ">>> Archive verified ($ACTUAL bytes)"

echo ">>> Extracting to ${HADOOP_DIR}..."
tar -xzf "$TGZ"
mkdir -p "$APP_DIR"
rm -rf "$HADOOP_DIR"
mv hadoop-3.5.0 "$HADOOP_DIR"

# Absolute JAVA_HOME in hadoop-env.sh (no variable reference)
JAVA_BIN="$(readlink -f "$(which java)")"
JAVA_HOME="${JAVA_BIN%/bin/java}"
ENV_SH="${HADOOP_DIR}/etc/hadoop/hadoop-env.sh"
if grep -q '^export JAVA_HOME=' "$ENV_SH"; then
  sed -i "s|^export JAVA_HOME=.*|export JAVA_HOME=${JAVA_HOME}|" "$ENV_SH"
else
  echo "export JAVA_HOME=${JAVA_HOME}" >> "$ENV_SH"
fi

# Environment snippet (used on all three nodes)
cat > /tmp/hadoop-bashrc.snippet <<'EOF'
export HADOOP_HOME=/home/hadoop/app/hadoop
export PATH=$HADOOP_HOME/bin:$HADOOP_HOME/sbin:$PATH
export HADOOP_LOG_DIR=/home/hadoop/logs
EOF

mkdir -p /home/hadoop/logs
if ! grep -q '^export HADOOP_HOME=' ~/.bashrc; then
  cat /tmp/hadoop-bashrc.snippet >> ~/.bashrc
fi
source ~/.bashrc

echo ">>> Distributing to node1 / node2..."
for h in node1 node2; do
  ssh "$h" "mkdir -p ${APP_DIR} /home/hadoop/logs"
  scp -rq "${HADOOP_DIR}" "hadoop@${h}:${APP_DIR}/"
  scp -q /tmp/hadoop-bashrc.snippet "hadoop@${h}:/tmp/"
  ssh "$h" "grep -q '^export HADOOP_HOME=' ~/.bashrc || cat /tmp/hadoop-bashrc.snippet >> ~/.bashrc"
  echo "    $h done"
done

echo "=== VERIFY ==="
for h in master node1 node2; do
  echo -n "$h -> "
  ssh "$h" "/home/hadoop/app/hadoop/bin/hadoop version | head -1"
done
echo "JAVA_HOME in hadoop-env.sh: ${JAVA_HOME}"
