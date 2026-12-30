#!/usr/bin/env bash
# Linux x86_64, Android NDK r27d, rustup with all four targets below installed.
set -euo pipefail
cd "$(dirname "$0")"
toolchain="${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME}/toolchains/llvm/prebuilt/linux-x86_64/bin"
out="${DIARY_JNI_OUT:-../../app/src/main/jniLibs}"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-$PWD/target}"
build_abi() {
    local target=$1 abi=$2 clang=$3
    local name=${target//-/_}
    local linker="$toolchain/${clang}26-clang"
    test -x "$linker"
    env "CARGO_TARGET_${name^^}_LINKER=$linker" RUSTFLAGS="-C link-arg=-Wl,-z,max-page-size=16384 -C link-arg=-Wl,-soname,libdiaryexport.so" \
        cargo build --release --locked --target "$target"
    install -Dm644 "$CARGO_TARGET_DIR/$target/release/libdiaryexport.so" "$out/$abi/libdiaryexport.so"
}
build_abi aarch64-linux-android arm64-v8a aarch64-linux-android
build_abi x86_64-linux-android x86_64 x86_64-linux-android
build_abi armv7-linux-androideabi armeabi-v7a armv7a-linux-androideabi
build_abi i686-linux-android x86 i686-linux-android
