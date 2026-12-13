#!/bin/bash
# Entfernt ALLE Testcontainer (nur bareos-test-*) und den Paket-Cache.
set -euo pipefail
. "$(dirname "$0")/lib.sh"
list=$(ls -d "$MACHINES/$PREFIX"* 2>/dev/null || true)
[ -z "$list" ] && { echo "nichts zu loeschen"; exit 0; }
echo "Wird geloescht:"; echo "$list"; echo "$CACHE"
if [ "${1:-}" != "-y" ]; then read -rp "Wirklich? (j/N) " a; [ "$a" = j ] || exit 1; fi
for d in $list; do systemctl stop "$(basename "$d").service" 2>/dev/null || true; rm -rf --one-file-system "$d"; done
rm -rf --one-file-system "$CACHE"
