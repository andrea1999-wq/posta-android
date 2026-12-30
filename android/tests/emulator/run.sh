#!/usr/bin/env bash
# Runs only on the GitHub-hosted Android runner. All mail stays in its disposable Posta/GreenMail fixture.
set -euo pipefail

D=$(mktemp -d)
F="$PWD/foto-emulatore"
mkdir -p "$F"
server=
emulator=
ADB="$ANDROID_HOME/platform-tools/adb"
cleanup() {
  "$ADB" logcat -d -t 1500 > "$F/logcat.txt" 2>&1 || true
  "$ADB" pull /data/local/tmp/posta-foto/. "$F" >/dev/null 2>&1 || true
  "$ADB" emu kill >/dev/null 2>&1 || true
  if [ -n "$emulator" ]; then kill "$emulator" 2>/dev/null || true; fi
  if [ -n "$server" ]; then kill "$server" 2>/dev/null || true; fi
  rm -rf "$D"
}
trap cleanup EXIT

sdk="$ANDROID_HOME/cmdline-tools/latest/bin"
tools="$ANDROID_HOME/build-tools/36.0.0"
jar="$ANDROID_HOME/platforms/android-36/android.jar"
image='system-images;android-35;default;x86_64'
sudo chmod a+rw /dev/kvm
"$sdk/sdkmanager" --install emulator platform-tools 'platforms;android-36' 'build-tools;36.0.0' "$image"
printf 'no\n' | "$sdk/avdmanager" create avd --name posta-ci --package "$image" --device pixel_6 --force
"$ANDROID_HOME/emulator/emulator" -avd posta-ci -no-window -no-audio -no-snapshot -no-boot-anim -gpu swiftshader -accel on > "$F/emulator.txt" 2>&1 &
emulator=$!

fixture="$D/server"
mkdir "$fixture"
curl -fsSL --retry 5 --retry-all-errors --retry-delay 5 \
  "https://github.com/$GITHUB_REPOSITORY_OWNER/posta-webui/releases/download/$POSTA_FIXTURE_TAG/posta-server.tgz" -o "$D/server.tgz"
tar -xzf "$D/server.tgz" -C "$fixture" ./posta || tar -xzf "$D/server.tgz" -C "$fixture" posta
chmod +x "$fixture/posta"
curl -fsSL --retry 5 --retry-all-errors --retry-delay 5 \
  https://repo1.maven.org/maven2/com/icegreen/greenmail-standalone/2.1.19/greenmail-standalone-2.1.19.jar -o "$D/greenmail.jar"
echo "0c605452f271d1c4e5a8f063f289b52703440f09fc53f9a835819175c15b5be8  $D/greenmail.jar" | sha256sum -c
npm install --no-save --no-package-lock --ignore-scripts imapflow
JAVA=$(command -v java) GREENMAIL_JAR="$D/greenmail.jar" POSTA_BIN="$fixture/posta" \
  node android/tests/server.mjs "$fixture" 18443 > "$F/fixture.txt" 2>&1 &
server=$!

# The original APK and the instrumentation share an ephemeral key, never the release key.
pass=$(openssl rand -hex 16)
keytool -genkeypair -keystore "$D/test.p12" -storepass "$pass" -alias ci -keyalg RSA -keysize 2048 -validity 1 -dname CN=Posta-CI >/dev/null
sign() { "$tools/apksigner" sign --ks "$D/test.p12" --ks-pass "pass:$pass" --v4-signing-enabled false --out "$2" "$1"; }
sign uscita/da-firmare.apk "$D/app.apk"
mkdir -p "$D/classes"
javac --release 11 -cp "$jar" -d "$D/classes" android/tests/emulator/ComposerChecks.java
"$tools/d8" --min-api 29 --lib "$jar" --output "$D" "$D"/classes/it/posta/ci/*.class
"$tools/aapt2" link -I "$jar" --manifest android/tests/emulator/AndroidManifest.xml -o "$D/instrumentation.apk"
(cd "$D"; zip -q instrumentation.apk classes.dex)
"$tools/zipalign" -f 4 "$D/instrumentation.apk" "$D/aligned.apk"
sign "$D/aligned.apk" "$D/tests.apk"

for i in $(seq 1 90); do
  [ -f "$fixture/pronto" ] && break
  kill -0 "$server" || { cat "$F/fixture.txt"; exit 1; }
  sleep 1
done
test -f "$fixture/pronto"
timeout 180 "$ADB" wait-for-device
for i in $(seq 1 120); do
  if [ "$("$ADB" shell getprop sys.boot_completed | tr -d '\r')" = 1 ]; then break; fi
  sleep 2
done
test "$("$ADB" shell getprop sys.boot_completed | tr -d '\r')" = 1
"$ADB" shell wm dismiss-keyguard
"$ADB" shell settings put secure show_ime_with_hard_keyboard 1
for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
  "$ADB" shell settings put global "$setting" 0
done
"$ADB" reverse tcp:18443 tcp:18443
"$ADB" shell mkdir -p /data/local/tmp/posta-foto
"$ADB" install -t "$D/app.apk"
"$ADB" install -t "$D/tests.apk"

# Accept only this fixture's key, exactly as if it were confirmed in the app.
pin=$(openssl x509 -in "$fixture/c.pem" -pubkey -noout | openssl pkey -pubin -outform DER | openssl dgst -sha256 -binary | openssl base64 -A)
cookie=$(curl -fsS -D - -o /dev/null -H 'x-posta: 1' -H 'Content-Type: application/json' \
  -d '{"username":"anna","password":"una-password-lunga"}' http://127.0.0.1:18447/auth/password/login \
  | awk 'tolower($1)=="set-cookie:" && $2 ~ /^__Host-posta=/{ sub(/;.*/, "", $2); print $2 }')
test -n "$cookie"
timeout 180 "$ADB" shell am instrument -w -e pin "$pin" -e cookie "$cookie" \
  it.posta.ci/.ComposerChecks | tee "$F/resoconto.txt"
grep -q '^INSTRUMENTATION_RESULT: screen-checks=3' "$F/resoconto.txt"
grep -q '^INSTRUMENTATION_CODE: -1' "$F/resoconto.txt"
