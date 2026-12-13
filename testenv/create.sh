#!/bin/bash
# create.sh 23|25|26 : Testserver als nspawn-Container anlegen.
set -euo pipefail
. "$(dirname "$0")/lib.sh"
VER=${1:?Version 23|25|26}
BASE=$(dir_of base); D=$(dir_of "$VER")
[ -e "$D" ] && { echo "$D existiert schon (destroy.sh)"; exit 1; }
mkdir -p "$CACHE"

if [ ! -e "$BASE/.ready" ]; then
  debootstrap --variant=minbase --include=systemd,systemd-sysv,dbus bookworm "$BASE" "$MIRROR"
  printf '#!/bin/sh\nexit 101\n' > "$BASE/usr/sbin/policy-rc.d"; chmod +x "$BASE/usr/sbin/policy-rc.d"
  in_chroot "$BASE" /bin/bash -c 'export DEBIAN_FRONTEND=noninteractive; apt-get update -q && apt-get install -qy postgresql unzip procps libjansson4 liblzo2-2 libtirpc3 libpam0g libacl1 libssl3 lsof lsb-base'
  touch "$BASE/.ready"
fi
cp -a "$BASE" "$D"

mkdir -p "$D/root/debs"
case $VER in
  25) SRC=$DEBS_OUT/25.1.3-132 ;;
  26) SRC=$(ls -d $DEBS_OUT/26.0.0*-132) ;;
  23) [ -n "$URL23" ] || [ -f "$CACHE/s23.zip" ] || { echo "URL23 setzen (ZIP mit Bareos-23-Paketen)"; exit 1; }
      [ -f "$CACHE/s23.zip" ] || curl -kfsS -o "$CACHE/s23.zip" "$URL23"
      SRC=$CACHE/23; mkdir -p "$SRC"; unzip -oq "$CACHE/s23.zip" -d "$SRC" ;;
  *) echo "unbekannte Version"; exit 1 ;;
esac
for p in common database-common database-postgresql database-tools director storage bconsole; do
  cp "$SRC"/bareos-${p}_*.deb "$D/root/debs/"
done
if [ "$VER" = 23 ]; then
  # Der Mirror liefert fuer 23 keinen File-Daemon: den von 25 getrennt nach /opt/fd entpacken.
  mkdir -p "$D/opt/fd"
  for p in common filedaemon; do dpkg-deb -x "$DEBS_OUT"/25.1.3-132/bareos-${p}_*.deb "$D/opt/fd"; done
else
  cp "$SRC"/bareos-filedaemon_*.deb "$SRC"/bareos-filedaemon-python*common_*.deb "$D/root/debs/" 2>/dev/null || cp "$SRC"/bareos-filedaemon_*.deb "$D/root/debs/"
fi
cp "$HERE"/inside/*.sh "$D/root/"
in_chroot "$D" /bin/bash /root/provision.sh "$VER"
"$HERE/up.sh" "$VER"
systemd-run -M "$PREFIX$VER" --pipe --wait -q /bin/bash /root/seed.sh
"$HERE/down.sh"
echo "Container $PREFIX$VER fertig."
