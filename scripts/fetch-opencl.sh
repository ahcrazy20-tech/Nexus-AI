#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
ndk="${ANDROID_SDK_ROOT:-${ANDROID_HOME:?Android SDK is required}}/ndk/28.2.13676358"
out="$PWD/app/vendor/opencl"
mkdir -p "$out/include" 
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
fetch() {
  local repo="$1" ref="$2" dest="$3"
  mkdir -p "$dest"
  curl --fail --location --retry 3 "https://github.com/KhronosGroup/$repo/archive/$ref.tar.gz" | tar -xz --strip-components=1 -C "$dest"
}
fetch OpenCL-Headers 7bb4d0f409b4f8087e1a978f67f508d6fe9f2e7f "$tmp/headers"
fetch OpenCL-ICD-Loader 0681b9e7c4dca4ce378cf09dbf299de28ff545ac "$tmp/loader"
cp -r "$tmp/headers/CL" "$out/include/"
cmake -S "$tmp/loader" -B "$tmp/build" -G Ninja -DCMAKE_BUILD_TYPE=Release -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
  -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=28 -DANDROID_STL=c++_shared \
  -DOPENCL_ICD_LOADER_HEADERS_DIR="$out/include" -DBUILD_TESTING=OFF -DOPENCL_ICD_LOADER_BUILD_TESTING=OFF
cmake --build "$tmp/build" --target OpenCL --parallel 2
cp -L "$tmp/build/libOpenCL.so" "$out/libOpenCL.so"
"$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" -d "$out/libOpenCL.so" | grep -E 'SONAME.*\[libOpenCL.so\]'
