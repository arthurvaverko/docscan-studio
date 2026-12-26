#!/bin/bash
set -e
cd "$(dirname "$0")"
SDK=/opt/android-sdk; BT=$SDK/build-tools/35.0.0; AJ=$SDK/platforms/android-34/android.jar
mkdir -p assets; cp ../index.html assets/index.html
rm -rf out && mkdir -p out/res out/cls
$BT/aapt2 compile --dir res -o out/res
$BT/aapt2 link out/res/*.flat -I $AJ --manifest AndroidManifest.xml -A assets --min-sdk-version 29 --target-sdk-version 34 --version-code 1 --version-name 1.0 -o out/base.apk
javac --release 11 -cp $AJ -d out/cls src/app/docscan/*.java
$BT/d8 --lib $AJ --min-api 29 --output out out/cls/app/docscan/*.class
(cd out && zip -q -j base.apk classes.dex)
$BT/zipalign -f 4 out/base.apk out/aligned.apk
[ -f debug.keystore ] || keytool -genkeypair -keystore debug.keystore -storepass android -keypass android -alias key -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=DocScan"
$BT/apksigner sign --ks debug.keystore --ks-pass pass:android --key-pass pass:android --out DocScanStudio.apk out/aligned.apk
$BT/apksigner verify DocScanStudio.apk && ls -la DocScanStudio.apk
