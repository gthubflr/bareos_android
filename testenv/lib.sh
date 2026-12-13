# Gemeinsame Werte. Alles liegt unter /var/lib/machines/bareos-test-*.
MACHINES=/var/lib/machines
PREFIX=bareos-test-
# Debian-Mirror fuer debootstrap (per Umgebungsvariable anpassbar)
MIRROR=${MIRROR:-http://deb.debian.org/debian}
# Ordner mit selbst gebauten Bareos-Paketen: <DEBS_OUT>/25.1.3-132 usw. (siehe create.sh)
DEBS_OUT=${DEBS_OUT:-$HOME/bareos-debs}
# ZIP mit den Bareos-23-Paketen (Director, Storage, Tools); muss gesetzt werden
URL23=${URL23:-}
CACHE=${CACHE:-"$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)/.cache"}
HERE="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
dir_of() { echo "$MACHINES/$PREFIX$1"; }
# Befehl in einem (nicht laufenden) Container ausfuehren, Host-Netzwerk.
in_chroot() { local d=$1; shift; systemd-nspawn -q --register=no -D "$d" --pipe "$@"; }
