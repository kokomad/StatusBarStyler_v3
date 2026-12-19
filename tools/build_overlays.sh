#!/usr/bin/env bash
# Builds one Runtime Resource Overlay APK per color in tools/colors.txt
# and puts them in app/src/main/assets/overlays/
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/usr/local/lib/android/sdk}}"
BT="$(ls -d "$SDK"/build-tools/* | sort -V | tail -1)"
JAR="$(ls -d "$SDK"/platforms/android-* | sort -V | tail -1)/android.jar"
OUT="$ROOT/app/src/main/assets/overlays"
WORK="$(mktemp -d)"
mkdir -p "$OUT"

keytool -genkeypair -keystore "$WORK/ov.jks" -storepass android -keypass android \
  -alias ov -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Overlay" >/dev/null 2>&1

cp "$ROOT/tools/colors.txt" "$OUT/colors.txt"

while read -r HEX NAME || [ -n "${HEX:-}" ]; do
  [ -z "${HEX:-}" ] && continue
  D="$WORK/$HEX"
  mkdir -p "$D/res/values"

  cat > "$D/AndroidManifest.xml" <<EOF
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    package="com.khader.sbtint.c$HEX">
    <uses-sdk android:minSdkVersion="29" android:targetSdkVersion="29" />
    <overlay android:targetPackage="com.android.systemui" />
    <application android:hasCode="false" />
</manifest>
EOF

  cat > "$D/res/values/colors.xml" <<EOF
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="light_mode_icon_color_single_tone">#FF$HEX</color>
    <color name="dark_mode_icon_color_single_tone">#FF$HEX</color>
    <color name="light_mode_icon_color_dual_tone_fill">#FF$HEX</color>
    <color name="dark_mode_icon_color_dual_tone_fill">#FF$HEX</color>
    <color name="light_mode_icon_color_dual_tone_background">#55$HEX</color>
    <color name="dark_mode_icon_color_dual_tone_background">#55$HEX</color>
    <color name="status_bar_clock_color">#FF$HEX</color>
</resources>
EOF

  "$BT/aapt2" compile --dir "$D/res" -o "$D/compiled.zip"
  "$BT/aapt2" link -o "$D/u.apk" -I "$JAR" --manifest "$D/AndroidManifest.xml" \
    --min-sdk-version 29 --target-sdk-version 29 "$D/compiled.zip"
  "$BT/zipalign" -f 4 "$D/u.apk" "$D/a.apk"
  "$BT/apksigner" sign --ks "$WORK/ov.jks" --ks-pass pass:android --key-pass pass:android \
    --out "$OUT/$HEX.apk" "$D/a.apk"
  echo "built $HEX"
done < "$ROOT/tools/colors.txt"
