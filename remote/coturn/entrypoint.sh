#!/bin/sh
set -eu
: "${TURN_AUTH_SECRET:?TURN_AUTH_SECRET is required}"
: "${TURN_PUBLIC_IP:?TURN_PUBLIC_IP is required}"
: "${TURN_REALM:?TURN_REALM is required}"
if [ "${#TURN_AUTH_SECRET}" -lt 32 ]; then
  echo "TURN_AUTH_SECRET too short" >&2
  exit 1
fi
cat > /tmp/cinema-turnserver.conf <<EOF
listening-ip=0.0.0.0
listening-port=3478
external-ip=${TURN_PUBLIC_IP}
realm=${TURN_REALM}
fingerprint
use-auth-secret
static-auth-secret=${TURN_AUTH_SECRET}
min-port=49160
max-port=49200
user-quota=4
total-quota=12
max-bps=600000
bps-capacity=3000000
stale-nonce=600
no-loopback-peers
no-multicast-peers
# Never permit TURN to proxy traffic into private/VPC/metadata IP ranges.
denied-peer-ip=0.0.0.0-0.255.255.255
denied-peer-ip=10.0.0.0-10.255.255.255
denied-peer-ip=100.64.0.0-100.127.255.255
denied-peer-ip=127.0.0.0-127.255.255.255
denied-peer-ip=169.254.0.0-169.254.255.255
denied-peer-ip=172.16.0.0-172.31.255.255
denied-peer-ip=192.168.0.0-192.168.255.255
denied-peer-ip=224.0.0.0-255.255.255.255
no-cli
no-tls
no-dtls
no-software-attribute
log-file=stdout
simple-log
EOF
chmod 600 /tmp/cinema-turnserver.conf
exec turnserver -c /tmp/cinema-turnserver.conf
