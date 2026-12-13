#!/bin/bash
# test-all.sh [Versionen] : Kern-Tests je Version, normal und mit Zertifikats-Director (verify, cn).
cd "$(dirname "$0")/.." && . ./env.sh
. testenv/lib.sh
mode() { timeout 90 systemd-run -M "$PREFIX$1" --pipe --wait -q /bin/bash -c "systemctl reset-failed bareos-director; bash /root/certs.sh $2" >/dev/null; sleep 2; }
run() { BAREOS_IT=$1 BAREOS_TLS=$2 timeout 500 "$GRADLE" --console=plain :core:test "${@:3}" 2>&1 | grep -E "^e:|BUILD|FAILED|Exception:|Expected" | head -8; }
for v in ${*:-23 25 26}; do
  D=$(dir_of "$v")
  # Reste eines abgebrochenen Laufs entfernen
  C=$D/etc/bareos/bareos-dir.d; [ -f "$C/director/bareos-dir.conf.orig" ] && cp "$C/director/bareos-dir.conf.orig" "$C/director/bareos-dir.conf"; rm -f "$C/console/certadmin.conf"
  testenv/down.sh; timeout 150 testenv/up.sh "$v" || continue
  cp testenv/inside/certs.sh "$D/root/certs.sh"
  mode "$v" off
  echo "-- $v normal"; run "$v" ""
  for m in verify cn; do mode "$v" $m; echo "-- $v Director $m"; run "$v" $m --tests '*Cert*IT'; done
  mode "$v" off
done
testenv/down.sh
