#!/usr/bin/env bash
# Install OpenJDK 17 and configure JAVA_HOME for the hadoop user (run as root).
# Usage (inside VM): curl -O http://192.168.88.1:8000/jdk-setup.sh && sudo bash jdk-setup.sh
set -euo pipefail

export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq openjdk-17-jdk

JAVA_BIN="$(readlink -f "$(which java)")"
JAVA_HOME="${JAVA_BIN%/bin/java}"

# Under sudo, ~ points to /root; write to the invoking user's bashrc explicitly.
TARGET_USER="${SUDO_USER:-hadoop}"
TARGET_HOME="$(getent passwd "$TARGET_USER" | cut -d: -f6)"
BASHRC="$TARGET_HOME/.bashrc"

if ! grep -q '^export JAVA_HOME=' "$BASHRC"; then
  {
    echo "export JAVA_HOME=$JAVA_HOME"
    echo 'export PATH=$JAVA_HOME/bin:$PATH'
  } >> "$BASHRC"
  chown "$TARGET_USER:$TARGET_USER" "$BASHRC"
fi

echo "JDK READY on $(hostname): JAVA_HOME=$JAVA_HOME"
java -version
