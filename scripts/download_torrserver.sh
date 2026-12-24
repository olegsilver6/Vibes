#!/usr/bin/env bash
set -euo pipefail

# Downloads official YouROK/TorrServer Android binaries into app/src/main/jniLibs
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
JNI_DIR="$ROOT_DIR/app/src/main/jniLibs"
BASE_URL="https://github.com/YouROK/TorrServer/releases/latest/download"

download_abi() {
  local abi="$1"
  local asset="$2"
  local target_dir="$JNI_DIR/$abi"
  local target_file="$target_dir/libtorrserver.so"

  mkdir -p "$target_dir"
  echo "Downloading $asset -> $target_file"
  curl -fL --retry 3 --retry-delay 2 -o "$target_file" "$BASE_URL/$asset"
  chmod +x "$target_file"
}

download_abi "arm64-v8a" "TorrServer-android-arm64"
download_abi "armeabi-v7a" "TorrServer-android-arm7"
download_abi "x86_64" "TorrServer-android-amd64"

echo "Done. TorrServer binaries installed under $JNI_DIR"
