#!/bin/bash
# Opens the app's real screens on the PC (Robolectric) against a server already started with android/tests/server.mjs.
# Usage: POSTA_SERVER=https://127.0.0.1:18443 [POSTA_PHOTOS=folder] android/tests/screenshots.sh
# In POSTA_ANDROID/robolectric: lista.txt (the Robolectric and JUnit jars) and jar/ (the android-all-instrumented ones).
set -euo pipefail
cd "$(dirname "$0")/../.."
T=${POSTA_ANDROID:-${POSTA_TOOLS:-../posta-strumenti}/android}; T=$(cd "$T" && pwd); O=$(mktemp -d); trap 'rm -rf "$O"' EXIT
"$T/bt/aapt2" compile --dir android/res -o "$O/res.zip"
"$T/bt/aapt2" link -o "$O/x.apk" -I "$T/android.jar" --manifest android/AndroidManifest.xml -A android/assets --java "$O/gen" --auto-add-overlay "$O/res.zip"
echo 'package it.posta.app; final class Channel { static final String BASE = "", SIGNATURE = ""; }' > "$O/gen/Channel.java"
"$T/jdk/bin/javac" -nowarn -Xlint:-options -encoding UTF-8 -cp "$T/android.jar" -d "$O/classi" "$O/gen/it/posta/app/R.java" "$O/gen/Channel.java"
R=$(paste -sd: "$T/robolectric/lista.txt")
"$T/jdk/bin/java" -Xmx1500m -cp "$T/kotlinc/lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn -no-jdk -no-stdlib -no-reflect -jvm-target 17 -cp "$T/android.jar:$T/kotlinc/lib/kotlin-stdlib.jar:$O/classi:$R" -d "$O/classi" android/kotlin android/tests/OnScreen.kt android/tests/ScreensTest.kt android/tests/MailScreensTest.kt android/tests/WritingTest.kt android/tests/NewsTest.kt android/tests/AnswersTest.kt android/tests/PdfTest.kt android/tests/InviteTest.kt android/tests/TabletTest.kt
mkdir -p "$O/classi/com/android/tools"
printf 'android_resource_apk=%s\nandroid_merged_manifest=%s\nandroid_custom_package=it.posta.app\n' "$O/x.apk" "$PWD/android/AndroidManifest.xml" > "$O/classi/com/android/tools/test_config.properties"
"$T/jdk/bin/java" -Xmx2g ${POSTA_ROBOLECTRIC_ONLINE:+-Drobolectric.offline=false} $([ -n "${POSTA_ROBOLECTRIC_ONLINE:-}" ] || printf %s "-Drobolectric.offline=true -Drobolectric.dependency.dir=$T/robolectric/jar") -cp "$O/classi:$T/kotlinc/lib/kotlin-stdlib.jar:$R:$T/android.jar" org.junit.runner.JUnitCore ${POSTA_TESTS:-it.posta.app.WritingTest it.posta.app.NewsTest it.posta.app.AnswersTest it.posta.app.PdfTest it.posta.app.InviteTest it.posta.app.TabletTest it.posta.app.ScreensTest it.posta.app.MailScreensTest}
