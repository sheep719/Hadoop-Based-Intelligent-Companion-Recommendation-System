#!/usr/bin/env bash
# Generate SSH keypair on master and distribute public key to all three nodes.
# Usage (on master, as hadoop user): curl -O http://192.168.88.1:8000/ssh-keys.sh && bash ssh-keys.sh
set -euo pipefail

mkdir -p ~/.ssh
chmod 700 ~/.ssh
[ -f ~/.ssh/id_rsa ] || ssh-keygen -t rsa -N '' -f ~/.ssh/id_rsa

for h in master node1 node2; do
  ssh-keyscan -H "$h" >> ~/.ssh/known_hosts 2>/dev/null || true
done
sort -u ~/.ssh/known_hosts -o ~/.ssh/known_hosts

chmod 600 ~/.ssh/id_rsa ~/.ssh/known_hosts

for h in master node1 node2; do
  echo ">>> ssh-copy-id hadoop@$h  (enter hadoop password when prompted)"
  ssh-copy-id "hadoop@$h"
done

echo "=== VERIFY ==="
for h in master node1 node2; do
  echo -n "$h -> "
  ssh -o BatchMode=yes "hadoop@$h" 'hostname'
done
