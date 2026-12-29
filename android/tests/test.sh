#!/bin/bash
# Prove che non hanno bisogno di un telefono. Uso: android/tests/test.sh [server impronta]   (POSTA_ANDROID come in scripts/android.mjs)
set -euo pipefail
cd "$(dirname "$0")/../.."
python3 android/tests/folders.py
T=${POSTA_ANDROID:-${POSTA_STRUMENTI:-../posta-strumenti}/android}; O=$(mktemp -d); trap 'rm -rf "$O"' EXIT
"$T/bt/aapt2" compile --dir android/res -o "$O/res.zip"
"$T/bt/aapt2" link -o "$O/x.apk" -I "$T/android.jar" --manifest android/AndroidManifest.xml -A android/assets --java "$O/gen" --auto-add-overlay "$O/res.zip"
echo 'package it.posta.app; final class Channel { static final String BASE = "", SIGNATURE = ""; }' > "$O/gen/Channel.java"
"$T/jdk/bin/javac" -nowarn -Xlint:-options -encoding UTF-8 -cp "$T/android.jar" -d "$O/classi" "$O/gen/it/posta/app/R.java" "$O/gen/Channel.java"
"$T/jdk/bin/java" -Xmx1500m -cp "$T/kotlinc/lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -nowarn -no-jdk -no-stdlib -no-reflect -jvm-target 11 -cp "$T/android.jar:$T/kotlinc/lib/kotlin-stdlib.jar:$O/classi" -d "$O/classi" android/kotlin android/tests/Tests.kt
"$T/jdk/bin/java" -cp "$O/classi:$T/kotlinc/lib/kotlin-stdlib.jar:$T/android.jar" it.posta.app.TestsKt android/kotlin "$@"
