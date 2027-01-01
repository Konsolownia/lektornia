#!/bin/bash
# Runs inside the chiaki-android-build image. Usage: build-in-container.sh <abi>
# /src = chiaki-ng tree, /native = this folder, /out = jniLibs, /work = scratch volume.
set -euo pipefail
rm -rf /work/src && mkdir -p /work/src
tar -C /src --exclude=.git --exclude=./android/app/build --exclude=.gradle --exclude=.cxx -cf - . | tar -C /work/src -xf -
cd /work/src
grep -rIlZ $'\r' . | xargs -0 -r sed -i 's/\r$//'
python3 /native/patch.py /work/src
cd android
chmod +x gradlew
sed -i "s/versionName chiakiVersion/versionName chiakiVersion\n        ndk { abiFilters '$1' }/" app/build.gradle
./gradlew --no-daemon -q :app:stripReleaseDebugSymbols
lib=$(find app/build/intermediates/stripped_native_libs/release -type d -path "*/lib/$1")
mkdir -p "/out/$1" && cp "$lib"/*.so "/out/$1/"
ls -la "/out/$1"
