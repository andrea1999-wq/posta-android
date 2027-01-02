#!/bin/bash
# An OpenVPN server on this computer, in front of the test server: 10.99.0.1:18443 answers only inside it. As root, on
# GitHub only. Usage: openvpn.sh FOLDER   It prints the .ovpn for the emulator, which sees this computer as 10.0.2.2.
set -euo pipefail
command -v openvpn > /dev/null || { apt-get update -qq; apt-get install -y -qq --no-install-recommends openvpn; } > /dev/null
mkdir -p "$1"; cd "$1"; d=$PWD
ec() { openssl req "$@" -newkey ec -pkeyopt ec_paramgen_curve:prime256v1 -nodes 2> /dev/null; }
ec -x509 -days 2 -subj /CN=ca -keyout ca.key -out ca.crt
for w in server client; do
  ec -subj "/CN=$w" -keyout $w.key -out $w.csr; printf 'extendedKeyUsage=%sAuth\nkeyUsage=digitalSignature\n' $w > x
  openssl x509 -req -in $w.csr -CA ca.crt -CAkey ca.key -CAcreateserial -days 2 -extfile x -out $w.crt 2> /dev/null
done
openvpn --genkey tls-crypt tc.key
printf '#!/bin/sh\n[ "$(head -1 "$1")" = anna ] && [ "$(tail -1 "$1")" = segreta ]\n' > check.sh; chmod 755 check.sh
openvpn --daemon --writepid "$d/pid" --log "$d/log" --port 11940 --proto udp --dev tun --topology subnet --server 10.99.0.0 255.255.255.0 \
  --ca ca.crt --cert server.crt --key server.key --dh none --tls-crypt tc.key --script-security 2 --auth-user-pass-verify "$d/check.sh" via-file --keepalive 5 20 --verb 3 --cd "$d"
for _ in $(seq 20); do ip addr | grep -q 'inet 10\.99\.0\.1' && break; sleep 1; done
ip addr | grep -q 'inet 10\.99\.0\.1'
# The test server listens on the computer itself only.
setsid python3 - > /dev/null 2>&1 <<'P' &
import socket, threading
def pour(a, b):
    try:
        while d := a.recv(65536): b.sendall(d)
    except OSError: pass
    for s in (a, b):
        try: s.shutdown(2)
        except OSError: pass
l = socket.create_server(("10.99.0.1", 18443))
while True:
    c, _ = l.accept(); s = socket.create_connection(("127.0.0.1", 18443))
    threading.Thread(target=pour, args=(c, s), daemon=True).start(); threading.Thread(target=pour, args=(s, c), daemon=True).start()
P
printf 'client\ndev tun\nproto udp\nremote 10.0.2.2 11940\nremote-cert-tls server\nauth-user-pass\n'
for t in ca:ca.crt cert:client.crt key:client.key tls-crypt:tc.key; do echo "<${t%%:*}>"; cat "${t#*:}"; echo "</${t%%:*}>"; done
