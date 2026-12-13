#!/bin/bash
# up.sh 23|25|26 : genau einen Testserver starten (Host-Netzwerk, Director auf 127.0.0.1:9101).
set -euo pipefail
. "$(dirname "$0")/lib.sh"
VER=${1:?Version 23|25|26}
D=$(dir_of "$VER"); [ -d "$D" ] || { echo "erst create.sh $VER"; exit 1; }
"$HERE/down.sh"
systemd-run -q --unit="$PREFIX$VER" --collect systemd-nspawn --keep-unit -b -q -M "$PREFIX$VER" -D "$D"
for i in $(seq 1 90); do
  if timeout 10 systemd-run -M "$PREFIX$VER" --pipe --wait --collect -q /bin/bash -c 'echo version | timeout 5 bconsole 2>/dev/null | grep -q Version:' 2>/dev/null; then echo "Bareos $VER laeuft"; exit 0; fi
  sleep 1
done
echo "Director $VER startet nicht"; exit 1
