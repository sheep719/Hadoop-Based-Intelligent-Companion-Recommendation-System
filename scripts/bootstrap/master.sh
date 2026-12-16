#!/usr/bin/env bash
# Bootstrap master node: switch DHCP -> static IP, auto-detect NIC and gateway.
# Usage (inside VM): curl -s http://192.168.88.1:8000/master.sh | sudo bash
set -euo pipefail

TARGET_IP="192.168.88.10"
NODE_NAME="master"

ROUTE="$(ip -o route get 1.1.1.1 2>/dev/null || true)"
NIC="$(echo "$ROUTE" | awk '{print $5}' | head -n1)"
GW="$(echo "$ROUTE" | awk '{print $3}' | head -n1)"

if [ -z "$NIC" ] || [ -z "$GW" ]; then
  echo "ERROR: cannot detect NIC/gateway from route. Check network." >&2
  exit 1
fi

echo "Detected NIC=$NIC GW=$GW -> $NODE_NAME ($TARGET_IP)"

mkdir -p /etc/cloud/cloud.cfg.d
printf 'network: {config: disabled}\n' > /etc/cloud/cloud.cfg.d/99-disable-network-config.cfg

rm -f /etc/netplan/*.yaml /etc/netplan/*.yml
cat > /etc/netplan/00-static.yaml <<EOF
network:
  version: 2
  ethernets:
    ${NIC}:
      dhcp4: false
      addresses: [${TARGET_IP}/24]
      routes:
        - to: default
          via: ${GW}
      nameservers:
        addresses: [8.8.8.8, 114.114.114.114]
EOF
chmod 600 /etc/netplan/00-static.yaml

hostnamectl set-hostname "$NODE_NAME"

cat > /etc/hosts <<'EOF'
127.0.0.1 localhost
::1 localhost ip6-localhost ip6-loopback
192.168.88.10 master
192.168.88.11 node1
192.168.88.12 node2
EOF

netplan apply

echo "DONE: $NODE_NAME -> $TARGET_IP"
ip -brief address show "$NIC"
