#!/bin/bash
# Fabrique cadre.apk. La clé de signature reste hors du dépôt : ../signature.jks
set -e
cd "$(dirname "$0")"; J=/usr/lib/android-sdk/platforms/android-23/android.jar
rm -rf out; mkdir -p out/c out/gen; cp -r src out/src
# Pour les essais : ADRESSE=http://... remplace l'album réel.
[ -z "$ADRESSE" ] || sed -i "s#https://script.google.com/macros[^\"]*#$ADRESSE#" out/src/fr/famille/cadre/Diaporama.java
aapt package -f -m -J out/gen -M AndroidManifest.xml -S res -A assets -I $J -F out/a.apk
javac -nowarn -source 8 -target 8 -encoding UTF-8 -bootclasspath $J -d out/c out/gen/fr/famille/cadre/R.java out/src/fr/famille/cadre/*.java
dalvik-exchange --dex --min-sdk-version=21 --output=out/classes.dex out/c
(cd out && aapt add a.apk classes.dex >/dev/null)
zipalign -f 4 out/a.apk out/b.apk
apksigner sign --ks ../signature.jks --ks-pass file:../signature.mdp --out ../cadre.apk out/b.apk
apksigner verify --min-sdk-version 21 -v ../cadre.apk | head -4
