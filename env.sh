# Quelle fuer alle Builds: . ./env.sh
SCRATCH=${BAREOS_SCRATCH:-/tmp/bareos-app-build}
# Eigenes SDK-Verzeichnis: vorhandene Teile verlinkt, Nachladungen landen hier statt in /opt.
export ANDROID_HOME="$SCRATCH/sdk"
if [ ! -d "$ANDROID_HOME" ]; then
  mkdir -p "$ANDROID_HOME"/{platforms,build-tools,licenses}
  for d in /opt/android-sdk/platforms/* /opt/android-sdk/build-tools/*; do ln -s "$d" "$ANDROID_HOME/${d#/opt/android-sdk/}"; done
  cp /opt/android-sdk/licenses/* "$ANDROID_HOME/licenses/"
  ln -s /opt/android-sdk/platform-tools "$ANDROID_HOME/platform-tools"
fi
export GRADLE_USER_HOME="$SCRATCH/gradle-home"
export ANDROID_USER_HOME="$SCRATCH/android-home"
export BAREOS_BUILD_DIR="$SCRATCH/build"
GRADLE="$SCRATCH/gradle-9.9.3/bin/gradle"
[ -x "$GRADLE" ] || { mkdir -p "$SCRATCH" && unzip -qo "$(dirname "${BASH_SOURCE[0]}")/.tools/gradle-9.9.3-bin.zip" -d "$SCRATCH"; }
g() { "$GRADLE" --console=plain "$@"; }
