#!/usr/bin/env bash
# Builds OrchardKiosk.apk without Android Studio.
# Needs (Ubuntu): sudo apt install openjdk-17-jdk aapt android-framework-res dalvik-exchange apksigner zipalign
# plus the API 34 class library from Maven Central (downloaded automatically):
#   org.robolectric:android-all:14-robolectric-10818077
set -euo pipefail
cd "$(dirname "$0")"

ANDROID_JAR="${ANDROID_JAR:-tools/android-all-14-robolectric-10818077.jar}"
FRAMEWORK_RES="${FRAMEWORK_RES:-/usr/share/android-framework-res/framework-res.apk}"
KEYSTORE="${KEYSTORE:-signing/orchard-kiosk.keystore}"
KS_PASS="${KS_PASS:-orchardkiosk}"

# Version number = number of commits, so every published build is newer than the last.
VERSION_CODE="${VERSION_CODE:-$(git rev-list --count HEAD 2>/dev/null || echo 1)}"
VERSION_NAME="${VERSION_NAME:-1.$VERSION_CODE}"
echo "== version $VERSION_NAME (code $VERSION_CODE)"

if [ ! -f "$ANDROID_JAR" ]; then
  mkdir -p "$(dirname "$ANDROID_JAR")"
  curl -fL -o "$ANDROID_JAR" \
    https://repo1.maven.org/maven2/org/robolectric/android-all/14-robolectric-10818077/android-all-14-robolectric-10818077.jar
fi

rm -rf build && mkdir -p build/gen build/classes build/dex

echo "== resources"
aapt package -f -m -J build/gen -M AndroidManifest.xml -S res -I "$FRAMEWORK_RES" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code "$VERSION_CODE" --version-name "$VERSION_NAME" -F build/app.unsigned.apk

echo "== compile"
javac -nowarn -Xlint:-options --release 8 -encoding UTF-8 -cp "$ANDROID_JAR" -d build/classes \
  $(find src build/gen -name '*.java')

echo "== dex"
dalvik-exchange --dex --min-sdk-version=26 --output=build/dex/classes.dex build/classes
(cd build/dex && aapt add ../app.unsigned.apk classes.dex >/dev/null)

echo "== align + sign"
zipalign -f 4 build/app.unsigned.apk build/app.aligned.apk
if [ ! -f "$KEYSTORE" ] && [ -n "${REQUIRE_KEYSTORE:-}" ]; then
  echo "Signing key $KEYSTORE is missing; refusing to make a new one." >&2
  exit 1
fi
if [ ! -f "$KEYSTORE" ]; then
  # Keep this file safe: updates must be signed with the same key to install over the old app.
  mkdir -p "$(dirname "$KEYSTORE")"
  keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -alias kiosk -keyalg RSA -keysize 3072 -validity 10000 -dname "CN=Orchard Surgery Kiosk" >/dev/null 2>&1
fi
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --ks-key-alias kiosk \
  --out OrchardKiosk.apk build/app.aligned.apk
apksigner verify OrchardKiosk.apk
mkdir -p download && cp OrchardKiosk.apk download/OrchardKiosk.apk
printf '{"versionCode": %s, "versionName": "%s"}\n' "$VERSION_CODE" "$VERSION_NAME" > download/version.json
echo "Built $(pwd)/OrchardKiosk.apk version $VERSION_NAME (and copied it, with version.json, to download/)"
