#!/bin/bash
# Prove che non hanno bisogno di un telefono. Uso: android/prove/prova.sh   (POSTA_ANDROID come in scripts/android.mjs)
set -euo pipefail
cd "$(dirname "$0")/../.."
T=${POSTA_ANDROID:-${POSTA_STRUMENTI:-../posta-strumenti}/android}; O=$(mktemp -d); trap 'rm -rf "$O"' EXIT
"$T/bt/aapt2" compile --dir android/res -o "$O/res.zip"
"$T/bt/aapt2" link -o "$O/x.apk" -I "$T/android.jar" --manifest android/AndroidManifest.xml --java "$O/gen" --auto-add-overlay "$O/res.zip"
echo 'package it.posta.app; final class Canale { static final String BASE = "", FIRMA = ""; }' > "$O/gen/Canale.java"
"$T/jdk/bin/javac" -nowarn -Xlint:-options -encoding UTF-8 -cp "$T/android.jar" -d "$O/classi" "$O/gen/it/posta/app/R.java" "$O/gen/Canale.java" android/java/it/posta/app/*.java android/prove/Prova*.java 2>&1 | grep -v '^Note:' || true
"$T/jdk/bin/java" -cp "$O/classi" it.posta.app.ProvaPacchetto
"$T/jdk/bin/java" -cp "$O/classi" it.posta.app.ProvaRete
"$T/jdk/bin/java" -cp "$O/classi:$T/android.jar" it.posta.app.ProvaTesti android/java/it/posta/app
