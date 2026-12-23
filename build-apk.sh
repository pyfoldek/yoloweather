#!/bin/sh
# Builds the signed APK next to the project. The key lives in ../yoloweather-key and never enters git.
set -e
cd "$(dirname "$0")"
export YOLOWEATHER_KEYSTORE="$PWD/../yoloweather-key/yoloweather.jks"
export YOLOWEATHER_KEYSTORE_PASSWORD="$(cat ../yoloweather-key/password.txt)"
./gradlew :app:assembleRelease --console=plain -q
v=$(sed -n 's/.*versionName = "\(.*\)".*/\1/p' app/build.gradle.kts)
cp app/build/outputs/apk/release/app-release.apk "../YoloWeather-$v.apk"
ls -l "../YoloWeather-$v.apk"
