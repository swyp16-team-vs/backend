#!/usr/bin/env bash
# 전달받은 Private Subnet CIDR의 트래픽을 NAT Instance의 기본 인터페이스로 포워딩합니다.
set -Eeuo pipefail

PRIVATE_SUBNET_CIDR="${private_subnet_cidr}"
export DEBIAN_FRONTEND=noninteractive

# Wait for the public route and Elastic IP before installing the firewall tools.
for attempt in $(seq 1 12); do
  if apt-get update; then
    break
  fi

  if [[ "$attempt" -eq 12 ]]; then
    echo "Unable to update package indexes for NAT setup." >&2
    exit 1
  fi

  sleep 10
done

apt-get install -y iptables-persistent

DEFAULT_INTERFACE="$(ip -4 route show default | awk '{print $5; exit}')"
if [[ -z "$DEFAULT_INTERFACE" ]]; then
  echo "Unable to find the default network interface." >&2
  exit 1
fi

# 재부팅 후에도 커널의 IPv4 포워딩 설정이 유지되도록 합니다.
cat >/etc/sysctl.d/99-nat-instance.conf <<'EOF'
net.ipv4.ip_forward=1
EOF
sysctl --system

# Private Subnet의 외부행 트래픽에 SNAT/MASQUERADE를 적용합니다.
iptables -t nat -C POSTROUTING \
  -s "$PRIVATE_SUBNET_CIDR" -o "$DEFAULT_INTERFACE" -j MASQUERADE \
  || iptables -t nat -A POSTROUTING \
    -s "$PRIVATE_SUBNET_CIDR" -o "$DEFAULT_INTERFACE" -j MASQUERADE

iptables -C FORWARD \
  -s "$PRIVATE_SUBNET_CIDR" -o "$DEFAULT_INTERFACE" -j ACCEPT \
  || iptables -A FORWARD \
    -s "$PRIVATE_SUBNET_CIDR" -o "$DEFAULT_INTERFACE" -j ACCEPT

iptables -C FORWARD \
  -d "$PRIVATE_SUBNET_CIDR" -i "$DEFAULT_INTERFACE" \
  -m conntrack --ctstate RELATED,ESTABLISHED -j ACCEPT \
  || iptables -A FORWARD \
    -d "$PRIVATE_SUBNET_CIDR" -i "$DEFAULT_INTERFACE" \
    -m conntrack --ctstate RELATED,ESTABLISHED -j ACCEPT

netfilter-persistent save
systemctl enable --now netfilter-persistent
