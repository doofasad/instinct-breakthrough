#!/bin/sh
# Builds the Breakthrough spike APK with no Gradle and no Android Studio.
# Needs: JDK 11+, Android build-tools 34, platform android-34, Kotlin 1.9 compiler.
# Point these at wherever they live on your machine.
SDK=${SDK:-$HOME/android-sdk}
BT=${BT:-$SDK/build-tools/34.0.0}
AJ=${AJ:-$SDK/platforms/android-34/android.jar}
KOTLINC=${KOTLINC:-$SDK/kotlinc/bin/kotlinc}
KSTDLIB=${KSTDLIB:-$SDK/kotlinc/lib/kotlin-stdlib.jar}

set -e
cd "$(dirname "$0")"
rm -rf build
mkdir -p build/classes build/dex

$BT/aapt2 compile --dir res -o build/res.zip
$BT/aapt2 link -o build/base.apk -I "$AJ" --manifest AndroidManifest.xml build/res.zip \
  --min-sdk-version 26 --target-sdk-version 34 --version-code 2 --version-name 2.0-spike

$KOTLINC -nowarn -jvm-target 1.8 -classpath "$AJ" -d build/classes $(find src -name '*.kt')

python3 - <<'PY'
import os, zipfile
with zipfile.ZipFile('build/classes.jar', 'w', zipfile.ZIP_DEFLATED) as z:
    for root, _, files in os.walk('build/classes'):
        for f in files:
            p = os.path.join(root, f)
            z.write(p, os.path.relpath(p, 'build/classes'))
PY

$BT/d8 --release --min-api 26 --lib "$AJ" --output build/dex build/classes.jar "$KSTDLIB"

python3 - <<'PY'
import zipfile, shutil
shutil.copy('build/base.apk', 'build/app-unsigned.apk')
with zipfile.ZipFile('build/app-unsigned.apk', 'a', zipfile.ZIP_DEFLATED) as z:
    z.write('build/dex/classes.dex', 'classes.dex')
PY

$BT/zipalign -f -p 4 build/app-unsigned.apk build/app-aligned.apk
$BT/apksigner sign --ks keystore/spike-debug.jks --ks-pass pass:breakthrough \
  --key-pass pass:breakthrough --min-sdk-version 26 \
  --out build/BreakthroughSpike-v2.apk build/app-aligned.apk

echo "built build/BreakthroughSpike-v2.apk"
