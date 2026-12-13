#!/bin/bash
# emu.sh create|start|stop|screenshot <datei> : Android-Emulator im nspawn-Container.
set -euo pipefail
. "$(dirname "$0")/lib.sh"
D=$(dir_of emu); UNIT=${PREFIX}emu
ADB=/opt/android-sdk/platform-tools/adb
case ${1:?create|start|stop|screenshot} in
create)
  BASE=$(dir_of base); [ -e "$BASE/.ready" ] || { echo "erst create.sh 25"; exit 1; }
  [ -e "$D" ] && { echo "$D existiert schon"; exit 1; }
  cp -a "$BASE" "$D"
  in_chroot "$D" /bin/bash -c 'export DEBIAN_FRONTEND=noninteractive; apt-get install -qy --no-install-recommends openjdk-17-jre-headless libpulse0 libnss3 libx11-6 libx11-xcb1 libxcomposite1 libxcursor1 libxi6 libxtst6 libasound2 libdbus-1-3 libxkbfile1 libgl1 libegl1 libxkbcommon0 libdrm2 libxdamage1 libgbm1 ca-certificates'
  systemd-nspawn -q --register=no -D "$D" --bind-ro=/opt/android-sdk/cmdline-tools:/opt/sdk/cmdline-tools --bind-ro=/opt/android-sdk/licenses:/mnt/licenses --pipe /bin/bash -c '
    set -e; mkdir -p /opt/sdk/licenses; cp /mnt/licenses/* /opt/sdk/licenses/
    M=$(ls -d /opt/sdk/cmdline-tools/*/bin | head -1)
    yes | $M/sdkmanager --sdk_root=/opt/sdk "emulator" "platform-tools" "system-images;android-35;google_apis;x86_64" >/dev/null
    export ANDROID_HOME=/opt/sdk
    echo no | $M/avdmanager create avd -n handy -k "system-images;android-35;google_apis;x86_64" --force >/dev/null
    C=/root/.android/avd/handy.avd/config.ini
    sed -i "/^hw.lcd\./d; /^hw.ramSize/d; /^skin\./d" $C
    printf "hw.lcd.width=720\nhw.lcd.height=1612\nhw.lcd.density=320\nhw.ramSize=2048\nhw.keyboard=yes\n" >> $C'
  echo "Emulator-Container fertig." ;;
start)
  # Sperrdateien eines hart beendeten Emulators entfernen
  systemctl is-active -q $UNIT.service || rm -rf "$D"/root/.android/avd/handy.avd/*.lock
  systemctl is-active -q $UNIT.service || systemd-run -q --unit=$UNIT --collect --property=DeviceAllow='/dev/kvm rwm' \
    systemd-nspawn --keep-unit -q -M $UNIT -D "$D" --bind=/dev/kvm --setenv=ANDROID_HOME=/opt/sdk --setenv=HOME=/root \
    /opt/sdk/emulator/emulator -avd handy -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot
  for i in $(seq 1 180); do
    [ "$($ADB -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && { echo "Emulator laeuft"; exit 0; }
    sleep 2
  done
  echo "Emulator startet nicht"; journalctl -u $UNIT --no-pager | tail -20; exit 1 ;;
stop) systemctl stop $UNIT.service 2>/dev/null || true ;;
screenshot) $ADB -s emulator-5554 exec-out screencap -p > "${2:?Datei}" ;;
esac
