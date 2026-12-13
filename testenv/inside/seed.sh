#!/bin/bash
set -euo pipefail
for i in $(seq 1 60); do echo version | bconsole 2>/dev/null | grep -q 'Version:' && break; sleep 1; done
run() { printf '%s\nwait\nquit\n' "$1" | bconsole >/dev/null; }
run 'run job=backup-bareos-fd level=Full yes'
echo neu > /srv/testdata/neu.txt
echo geaendert > "/srv/testdata/a;b.txt"
run 'run job=backup-bareos-fd level=Incremental yes'
run 'run job="Job mit Leerzeichen" level=Full yes'
printf 'list jobs\nquit\n' | bconsole
