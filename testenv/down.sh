#!/bin/bash
. "$(dirname "$0")/lib.sh"
for v in 23 25 26; do
  if systemctl is-active -q "$PREFIX$v.service"; then systemctl stop "$PREFIX$v.service"; fi
done
exit 0
