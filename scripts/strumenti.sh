#!/bin/bash
# Prepares the Android tools in ../posta-strumenti/android, taken from the SDK in ANDROID_HOME and from Java in
# JAVA_HOME, and the Kotlin compiler.
# With "firma" only what is needed to sign.
set -euo pipefail
cd "$(dirname "$0")/.."
T=${POSTA_STRUMENTI:-../posta-strumenti}/android; mkdir -p "$T"
J=${JAVA_HOME_21_X64:-${JAVA_HOME:?}}; : "${ANDROID_HOME:?}"
if [ ! -f "$ANDROID_HOME/platforms/android-36/android.jar" ] || [ ! -x "$ANDROID_HOME/build-tools/36.0.0/aapt2" ]; then
  (yes || true) | "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" --install 'platforms;android-36' 'build-tools;36.0.0' > /dev/null
fi
ln -sfn "$ANDROID_HOME/platforms/android-36/android.jar" "$T/android.jar"; ln -sfn "$ANDROID_HOME/build-tools/36.0.0" "$T/bt"; ln -sfn "$J" "$T/jdk"
"$T/jdk/bin/java" -version 2>&1 | head -1; "$T/bt/aapt2" version
if [ "${1:-}" != firma ] && [ ! -f "$T/kotlinc/build.txt" ]; then
  Z=$(mktemp); trap 'rm -f "$Z"' EXIT
  curl -sSfL --proto '=https' --retry 3 -o "$Z" https://github.com/JetBrains/kotlin/releases/download/v2.5.0/kotlin-compiler-2.5.0.zip
  echo "eed3e0c994d7588d27f74e80c5623a97118006d78ed2c5bb756af97903815a27  $Z" | sha256sum -c --quiet
  python3 -I -m zipfile -e "$Z" "$T"
fi
