#!/usr/bin/env bash
# Runs only on the GitHub-hosted Android runner. All mail stays in its disposable Posta/GreenMail fixture.
set -euo pipefail

D=$(mktemp -d)
F="$PWD/foto-emulatore"
mkdir -p "$F"
server=
proxy=
ADB="$ANDROID_HOME/platform-tools/adb"
cleanup() {
  timeout 10 "$ADB" logcat -d -t 1500 > "$F/logcat.txt" 2>&1 || true
  timeout 10 "$ADB" pull /data/local/tmp/posta-foto/. "$F" >/dev/null 2>&1 || true
  if [ -n "$proxy" ]; then kill "$proxy" 2>/dev/null || true; fi
  if [ -n "$server" ]; then kill "$server" 2>/dev/null || true; fi
  rm -rf "$D"
}
trap cleanup EXIT

tools="$ANDROID_HOME/build-tools/36.0.0"
jar="$ANDROID_HOME/platforms/android-36/android.jar"
echo "Preparing the disposable mail server"
fixture="$D/server"
mkdir "$fixture"
curl -fsSL --connect-timeout 10 --max-time 35 --retry 3 --retry-all-errors --retry-delay 5 \
  "https://github.com/$GITHUB_REPOSITORY_OWNER/posta-webui/releases/download/$POSTA_FIXTURE_TAG/posta-server.tgz" -o "$D/server.tgz"
tar -xzf "$D/server.tgz" -C "$fixture" ./posta || tar -xzf "$D/server.tgz" -C "$fixture" posta
chmod +x "$fixture/posta"
curl -fsSL --connect-timeout 10 --max-time 35 --retry 3 --retry-all-errors --retry-delay 5 \
  https://repo1.maven.org/maven2/com/icegreen/greenmail-standalone/2.1.19/greenmail-standalone-2.1.19.jar -o "$D/greenmail.jar"
echo "0c605452f271d1c4e5a8f063f289b52703440f09fc53f9a835819175c15b5be8  $D/greenmail.jar" | sha256sum -c
timeout 90 npm install --no-save --no-package-lock --ignore-scripts imapflow
JAVA=$(command -v java) POSTA_ASSISTANT=1 GREENMAIL_JAR="$D/greenmail.jar" POSTA_BIN="$fixture/posta" \
  node android/tests/server.mjs "$fixture" 18443 > "$F/fixture.txt" 2>&1 &
server=$!

# The original APK and the instrumentation share an ephemeral key, never the release key.
pass=$(openssl rand -hex 16)
keytool -genkeypair -keystore "$D/test.p12" -storepass "$pass" -alias ci -keyalg RSA -keysize 2048 -validity 1 -dname CN=Posta-CI >/dev/null
sign() { "$tools/apksigner" sign --ks "$D/test.p12" --ks-pass "pass:$pass" --v4-signing-enabled false --out "$2" "$1"; }
sign uscita/da-firmare.apk "$D/app.apk"
mkdir -p "$D/classes"
javac --release 11 -cp "$jar" -d "$D/classes" android/tests/emulator/*.java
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
echo "Installing the two APKs on the booted emulator"
"$ADB" shell wm dismiss-keyguard
"$ADB" shell settings put secure show_ime_with_hard_keyboard 1
# "Pixel Launcher isn't responding", on a machine this slow, would cover the app. If ours stops, the checks say it anyway.
"$ADB" shell settings put global hide_error_dialogs 1
# One already there from the start goes away with whoever it's about.
"$ADB" shell am force-stop com.google.android.apps.nexuslauncher || true
for setting in window_animation_scale transition_animation_scale animator_duration_scale; do
  "$ADB" shell settings put global "$setting" 0
done
"$ADB" reverse tcp:18443 tcp:18443
node android/tests/emulator/proxy.mjs 18448 18449 18443 > "$F/proxy.txt" 2>&1 &
proxy=$!
"$ADB" reverse tcp:18448 tcp:18448; "$ADB" reverse tcp:18449 tcp:18449
"$ADB" shell mkdir -p /data/local/tmp/posta-foto
# Over the version people have now, with what it had left: Android must take it as an update.
# Not through the API: without a token it refuses the shared machines of GitHub now and then.
latest="https://github.com/$GITHUB_REPOSITORY_OWNER/posta-android/releases/latest/download"
before=$(curl -fsSL --max-time 35 --retry 3 --retry-all-errors "$latest/ultima.txt" | grep -o 'Posta-[0-9.]*\.apk' | head -1)
test -n "$before"
curl -fsSL --max-time 60 --retry 3 --retry-all-errors "$latest/$before" -o "$D/before-signed.apk"
sign "$D/before-signed.apk" "$D/before.apk"
"$ADB" install -t "$D/before.apk"
"$ADB" shell am start -W -n it.posta.app/.MainActivity
"$ADB" install -r -t "$D/app.apk"
"$ADB" shell pm grant it.posta.app android.permission.POST_NOTIFICATIONS || true
"$ADB" install -t "$D/tests.apk"

# Accept only this fixture's key, exactly as if it were confirmed in the app.
pin=$(openssl x509 -in "$fixture/c.pem" -pubkey -noout | openssl pkey -pubin -outform DER | openssl dgst -sha256 -binary | openssl base64 -A)
cookie=$(curl -fsS -D - -o /dev/null -H 'x-posta: 1' -H 'Content-Type: application/json' \
  -d '{"username":"anna","password":"una-password-lunga"}' http://127.0.0.1:18447/auth/password/login \
  | awk 'tolower($1)=="set-cookie:" && $2 ~ /^__Host-posta=/{ sub(/;.*/, "", $2); print $2 }')
test -n "$cookie"
# The seconds to change one's mind, no question about the reading pixel, and Italian whatever the emulator speaks.
curl -fsS -X PUT -H 'x-posta: 1' -H 'Content-Type: application/json' -H "cookie: $cookie" -d '{"undoSendSeconds":20,"askTracking":false,"language":"it"}' http://127.0.0.1:18447/api/preferences >/dev/null
timeout 180 "$ADB" shell am instrument -w -e pin "$pin" -e cookie "$cookie" \
  it.posta.ci/.ComposerChecks | tee "$F/resoconto.txt"
grep -q '^INSTRUMENTATION_RESULT: screen-checks=3' "$F/resoconto.txt"
grep -q '^INSTRUMENTATION_CODE: -1' "$F/resoconto.txt"

echo "The mail as one uses it: reading, answering, stopping, sending, the assistant, a ready-made reply, an answer awaited, a summary"
"$ADB" logcat -c || true
# All of it through an HTTP proxy with a password, and the tablet through a SOCKS5 one.
timeout 360 "$ADB" shell am instrument -w -e way http -e pin "$pin" -e cookie "$cookie" it.posta.ci/.MailChecks | tee "$F/resoconto-posta.txt"
grep -q '^INSTRUMENTATION_RESULT: screen-checks=5' "$F/resoconto-posta.txt"
grep -q '^INSTRUMENTATION_CODE: -1' "$F/resoconto-posta.txt"
node android/tests/emulator/arrived.mjs 18445

echo "As large as a tablet"
"$ADB" shell wm size 1600x2560; "$ADB" shell wm density 240
timeout 120 "$ADB" shell am instrument -w -e pin "$pin" -e cookie "$cookie" -e tablet 1 -e way socks5 it.posta.ci/.MailChecks | tee "$F/resoconto-tablet.txt"
"$ADB" shell wm size reset; "$ADB" shell wm density reset
grep -q '^INSTRUMENTATION_RESULT: screen-checks=1' "$F/resoconto-tablet.txt"

grep -q "passa da HTTP" "$F/proxy.txt"
grep -q "passa da SOCKS5" "$F/proxy.txt"

echo "Through an OpenVPN inside the app, with the real engine: on the other side the server answers only there"
profile=$(sudo bash android/tests/emulator/openvpn.sh "$D/vpn" | base64 -w0)
timeout 150 "$ADB" shell am instrument -w -e pin "$pin" -e cookie "$cookie" -e tablet 2 -e way openvpn -e profile "$profile" it.posta.ci/.MailChecks | tee "$F/resoconto-openvpn.txt" || true
sudo cp "$D/vpn/log" "$F/openvpn.txt"; sudo chmod a+r "$F/openvpn.txt"; sudo kill "$(sudo cat "$D/vpn/pid")"; sudo rm -rf "$D/vpn"
grep -q '^INSTRUMENTATION_RESULT: screen-checks=1' "$F/resoconto-openvpn.txt"

for theme in light sepia dark; do
  for scena in editor tastiera; do
    "$ADB" pull "/data/local/tmp/posta-foto/$theme-$scena.png" "$F/$theme-$scena.png"
    test -s "$F/$theme-$scena.png"
  done
done
