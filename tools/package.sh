#!/usr/bin/env bash
# Alternate build path for ARM64 Linux. The Gradle project can also be opened in Android Studio.
set -euo pipefail
cd "$(dirname "$0")/.."
: "${ANDROID_JAR:?Missing android.jar}" "${BC_JAR:?Missing bcprov-jdk18on}" "${R8_JAR:?Missing r8.jar}" "${APKSIGNER_JAR:?Missing apksigner.jar}"
: "${KEY_DIR:=$HOME/.local/share/suibi-signing}"
export LC_ALL=C.UTF-8
umask 077
version_code=$(awk '$1=="versionCode" {print $2; exit}' app/build.gradle)
version_name=$(awk '$1=="versionName" {print $2; exit}' app/build.gradle | tr -d "'")
[[ "$version_code" =~ ^[0-9]+$ && "$version_name" =~ ^[0-9]+[.][0-9]+[.][0-9]+(-beta[.][0-9]+)?$ ]] || exit 1
mkdir -p build
source tools/markdown.sh
out=$(mktemp -d build/assemble.XXXXXXXX)
trap 'test ! -d "$out" || python3 -c "import shutil,sys;shutil.rmtree(sys.argv[1])" "$out"' EXIT
mkdir -p "$out"/{classes,dex}
javac --release 8 -encoding UTF-8 -cp "$ANDROID_JAR:$BC_JAR:$MD_CP" -d "$out/classes" $(find app/src/main/java index/src/main/java vault/src/main/java domain/src/main/java text/src/main/java -name '*.java')
jar cf "$out/program.jar" -C "$out/classes" .
sed 's|<manifest |<manifest package="ink.suibi" android:versionCode="'"$version_code"'" android:versionName="'"$version_name"'" |' app/src/main/AndroidManifest.xml > "$out/AndroidManifest.xml"
aapt2 compile --dir app/src/main/res -o "$out/res.zip"
aapt2 link -I "${RES_JAR:-$ANDROID_JAR}" -o "$out/base.apk" --min-sdk-version 26 --target-sdk-version 35 --manifest "$out/AndroidManifest.xml" -A app/src/main/assets "$out/res.zip"
java -Xmx1400m -cp "$R8_JAR" com.android.tools.r8.R8 --no-data-resources --release --min-api 26 --thread-count 3 --lib "$ANDROID_JAR" --pg-conf app/keep.pro --pg-map-output "$out/map.txt" --output "$out/dex" "$out/program.jar" "$BC_JAR" "${MD_JARS[@]}"
python3 - "$out" "$MD_DIR/commonmark.jar" <<'PY'
from pathlib import Path
import zipfile,sys
out=Path(sys.argv[1])
with zipfile.ZipFile(out/'base.apk','a') as z:
    entity='org/commonmark/internal/util/entities.txt'
    with zipfile.ZipFile(sys.argv[2]) as lib:z.writestr(entity,lib.read(entity),zipfile.ZIP_DEFLATED)
    for dex in (out/'dex').glob('*.dex'):z.write(dex,dex.name,zipfile.ZIP_DEFLATED)
PY
zipalign -f -p 4 "$out/base.apk" "$out/aligned.apk"
mkdir -p "$KEY_DIR"
if ! test -e "$KEY_DIR/release.p12"; then
  if ! test -e "$KEY_DIR/pass"; then python3 -c 'import secrets;print(secrets.token_hex(28))' > "$KEY_DIR/pass"; fi
  keytool -genkeypair -alias suibi -keyalg RSA -keysize 3072 -validity 12000 -keystore "$KEY_DIR/release.p12" -storetype PKCS12 -storepass:file "$KEY_DIR/pass" -dname "CN=Suibi Offline Android"
fi
apk="$out/Suibi-$version_name.apk"
java -jar "$APKSIGNER_JAR" sign --ks "$KEY_DIR/release.p12" --ks-key-alias suibi --ks-pass "file:$KEY_DIR/pass" --v4-signing-enabled false --out "$apk" "$out/aligned.apk"
java -jar "$APKSIGNER_JAR" verify --verbose --print-certs "$apk"
zipalign -c 4 "$apk"
aapt2 dump badging "$apk" | head -22
sha256sum "$apk"
mkdir -p build/release
cp "$apk" "build/release/Suibi-$version_name.apk"
cp "$out/map.txt" "build/release/map-$version_name.txt"
