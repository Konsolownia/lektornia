#!/bin/bash
# Rebuilds the native streaming library from ../../chiaki-ng, one container per ABI.
# Needs Docker and the chiaki-android-build image (see Dockerfile).
set -uo pipefail
cd "$(dirname "$0")"
export MSYS_NO_PATHCONV=1
here=$(pwd -W 2>/dev/null || pwd)
mkdir -p ../app/src/main/jniLibs build
pids=()
for abi in arm64-v8a x86_64; do
  docker run --rm -v "lektornia-native-$abi:/work" -v "$here/../../chiaki-ng:/src:ro" -v "$here:/native:ro" \
    -v "$here/../app/src/main/jniLibs:/out" chiaki-android-build bash /native/build-in-container.sh $abi \
    > "build/$abi.log" 2>&1 &
  pids+=($!)
done
fail=0
for p in "${pids[@]}"; do wait "$p" || fail=1; done
for l in build/*.log; do echo "== $l"; tail -n 8 "$l"; done
exit $fail
