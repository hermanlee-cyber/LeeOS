set -eu
cd "$(dirname "$0")"
SDK="${ANDROID_SDK_ROOT:-${AND:+$AND/SDK}}"; : "${SDK:?Set ANDROID_SDK_ROOT or AND}"
TOOLS="$SDK/build-tools/${BUILD_TOOLS_VERSION:-36.0.0}"; PLATFORM="$SDK/platforms/android-35/android.jar"
if [ -n "${AND:-}" ]; then export JAVA_HOME="$AND/OpenJDK"; fi
export PATH="${JAVA_HOME:+$JAVA_HOME/bin:}$TOOLS:$PATH"
test -f libs/zxing-core-3.5.3.jar || { echo 'Obtain ZXing core 3.5.3 from Maven Central (see README).'; exit 2; }
# A personal CA may be provided locally in app/src/main/res/raw/leeos_ai_cert.pem.
# Without it the safe-default private HTTPS client remains unpaired.
mkdir -p out/classes out/dex
cp libs/zxing-core-3.5.3.jar out/zxing.jar
aapt2 compile --dir app/src/main/res -o out/res.zip
aapt2 link -o out/unsigned.apk --manifest app/src/main/AndroidManifest.xml -I "$PLATFORM" out/res.zip
javac -source 8 -target 8 -encoding UTF-8 -proc:none -bootclasspath "$PLATFORM:$TOOLS/core-lambda-stubs.jar" -classpath out/zxing.jar -d out/classes app/src/main/java/com/lee/rokidos/*.java
jar cf out/classes.jar -C out/classes .
d8 --min-api 26 --lib "$PLATFORM" --output out/dex out/classes.jar out/zxing.jar
(cd out/dex; zip -q ../unsigned.apk classes.dex)
zipalign -f 4 out/unsigned.apk out/LeeOS-v0.4.58-unsigned.apk
zipalign -c 4 out/LeeOS-v0.4.58-unsigned.apk
aapt2 dump badging out/LeeOS-v0.4.58-unsigned.apk | grep '^package:'
