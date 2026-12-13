#!/bin/bash
# certs.sh [off|verify|cn] : Director mit eigener Test-CA und Zertifikatspruefung (wie in vielen Installationen).
set -euo pipefail
MODE=${1:-verify}
T=/etc/bareos/tls; D=/etc/bareos/bareos-dir.d/director/bareos-dir.conf
mkdir -p $T
if [ ! -f $T/ca.pem ]; then
  openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -subj "/CN=Test-CA" -keyout $T/ca.key -out $T/ca.pem 2>/dev/null
  for n in dir.test console.test fremd.test; do
    openssl req -newkey rsa:2048 -nodes -subj "/CN=$n" -keyout $T/$n.key -out $T/$n.csr 2>/dev/null
    printf 'subjectAltName=DNS:%s\n' $n > $T/$n.ext
    openssl x509 -req -in $T/$n.csr -CA $T/ca.pem -CAkey $T/ca.key -CAcreateserial -days 3650 -extfile $T/$n.ext -out $T/$n.pem 2>/dev/null
  done
fi
chown -R root:bareos $T; chmod 640 $T/*; chmod 750 $T
[ -f $D.orig ] || cp $D $D.orig
cp $D.orig $D
if [ "$MODE" != off ]; then
  extra="  TLS Enable = yes\n  TLS Verify Peer = yes\n  TLS CA Certificate File = $T/ca.pem\n  TLS Certificate = $T/dir.test.pem\n  TLS Key = $T/dir.test.key"
  [ "$MODE" = cn ] && extra="$extra\n  TLS Allowed CN = \"console.test\""
  sed -i "0,/^}/s||$extra\n}|" $D
fi
# Console wie in einer gehaerteten Installation: TLS Require, Verify Peer, Allowed CN, eigene Zertifikate.
C=/etc/bareos/bareos-dir.d/console/certadmin.conf
if [ "$MODE" != off ]; then
  printf 'Console {\n  Name = "cert-admin"\n  Password = "secret"\n  Profile = "webui-admin"\n  TLS Enable = yes\n  TLS Require = yes\n  TLS Verify Peer = yes\n  TLS Allowed CN = "dir.test"\n  TLS CA Certificate File = %s/ca.pem\n  TLS Key = %s/console.test.key\n  TLS Certificate = %s/console.test.pem\n}\n' $T $T $T > $C
  chmod 644 $C
else
  rm -f $C
fi
systemctl restart bareos-director; sleep 2; systemctl is-active bareos-director
