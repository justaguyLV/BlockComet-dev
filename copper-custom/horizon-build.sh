#!/usr/bin/env bash
# Builds the branded Horizon APK for $ABI into horizon-apks/ (CI job horizon-ui).
set -eux
git init hz && cd hz
git fetch --depth 1 https://github.com/GoyDevv/Horizon-Android "$HORIZON_SHA"
git checkout -q FETCH_HEAD
python3 ../copper-custom/rebrand.py .
python3 ../copper-custom/horizon-extras.py . || echo "horizon-extras failed; continuing without it"
python3 ../copper-custom/horizon-record.py . || echo "horizon-record failed; continuing without it"
python3 ../copper-custom/horizon-prepare-fix.py .
sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
"$sdkmanager" --sdk_root="$ANDROID_HOME" 'platforms;android-35' 'build-tools;35.0.0' 'ndk;28.2.13676358'
rustup show
case "$ABI" in arm64-v8a) rustup target add aarch64-linux-android ;; *) rustup target add armv7-linux-androideabi ;; esac
python3 tools/android_prepare.py --java-home "$JAVA_HOME"
python3 tools/android_build.py --abi "$ABI" --public --profile release \
  --sdk "$ANDROID_HOME" --java-home "${JAVA_HOME_17_X64:-$JAVA_HOME}" --gradle "$(command -v gradle)" \
  --ndk-version 28.2.13676358 --build-tools-version 35.0.0
mkdir -p ../horizon-apks
cp ".local/android/apk/$ABI/horizon-android-public.apk" "../horizon-apks/$ABI.apk"
