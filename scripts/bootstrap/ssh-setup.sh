#!/usr/bin/env bash
# Install and start OpenSSH server (run on each of the three nodes as root).
# Usage (inside VM): curl -O http://192.168.88.1:8000/ssh-setup.sh && sudo bash ssh-setup.sh
set -euo pipefail

export DEBIAN_FRONTEND=noninteractive
apt-get update -qq
apt-get install -y -qq openssh-server
systemctl enable --now ssh
systemctl is-active --active ssh

echo "SSH READY on $(hostname) ($(ip -4 -brief addr show | awk '{print $3}' | head -n1))"
