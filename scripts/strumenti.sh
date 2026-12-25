#!/bin/bash
# Prepara in ../posta-strumenti/android gli strumenti di Android, presi dall'SDK in ANDROID_HOME e da Java in JAVA_HOME.
set -euo pipefail
cd "$(dirname "$0")/.."
T=${POSTA_STRUMENTI:-../posta-strumenti}/android; mkdir -p "$T"
J=${JAVA_HOME_21_X64:-${JAVA_HOME:?}}; : "${ANDROID_HOME:?}"
if [ ! -f "$ANDROID_HOME/platforms/android-36/android.jar" ] || [ ! -x "$ANDROID_HOME/build-tools/36.0.0/aapt2" ]; then
  (yes || true) | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install 'platforms;android-36' 'build-tools;36.0.0' > /dev/null
fi
ln -sfn "$ANDROID_HOME/platforms/android-36/android.jar" "$T/android.jar"; ln -sfn "$ANDROID_HOME/build-tools/36.0.0" "$T/bt"; ln -sfn "$J" "$T/jdk"
"$T/jdk/bin/java" -version 2>&1 | head -1; "$T/bt/aapt2" version
