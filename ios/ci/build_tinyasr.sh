#!/bin/bash
# Builds tinyasr (Rust, C API) as ios/Vendor/TinyASR.xcframework: device arm64 + simulator (arm64 + x86_64), and a
# macOS arm64 libtinyasr.a for the CI smoke test (ios/Vendor/macos/). Pinned commit; see ios/third_party/tinyasr/MATRAKI.md.
set -euo pipefail
COMMIT=388ffb2eb7d3ba39d9c6b39272f2d6a47b1dc454
IOS="$(cd "$(dirname "$0")/.." && pwd)"
SRC="${RUNNER_TEMP:-/tmp}/tinyasr-src"
OUT="$IOS/Vendor"
if [ ! -d "$SRC/.git" ]; then
  # partial + sparse clone: the repo also holds ~1.3 GB of models we don't need here
  git clone -q --filter=blob:none --no-checkout https://github.com/dkaraush/tinyasr "$SRC"
  git -C "$SRC" sparse-checkout set --no-cone /src /include /Cargo.toml /LICENSE
fi
git -C "$SRC" fetch -q --depth 1 origin "$COMMIT" || true
git -C "$SRC" checkout -q "$COMMIT"
git -C "$SRC" log -1 --format='tinyasr %H %ci'
rustup --version >/dev/null 2>&1 || { curl -sSf https://sh.rustup.rs | sh -s -- -y --profile minimal; source "$HOME/.cargo/env"; }
rustup target add aarch64-apple-ios aarch64-apple-ios-sim x86_64-apple-ios aarch64-apple-darwin
rustc --version
export IPHONEOS_DEPLOYMENT_TARGET=16.0 MACOSX_DEPLOYMENT_TARGET=12.0
for T in aarch64-apple-ios aarch64-apple-ios-sim x86_64-apple-ios aarch64-apple-darwin; do
  cargo build -q --release --features c-api --target "$T" --manifest-path "$SRC/Cargo.toml"
done
L="$SRC/target"
rm -rf "$OUT/TinyASR.xcframework" "$OUT/h" "$OUT/dev" "$OUT/sim" "$OUT/macos"
mkdir -p "$OUT/h" "$OUT/dev" "$OUT/sim" "$OUT/macos"
cp "$SRC/include/tinyasr.h" "$IOS/third_party/tinyasr/module.modulemap" "$OUT/h/"
cp "$L/aarch64-apple-ios/release/libtinyasr.a" "$OUT/dev/"
lipo -create "$L/aarch64-apple-ios-sim/release/libtinyasr.a" "$L/x86_64-apple-ios/release/libtinyasr.a" -output "$OUT/sim/libtinyasr.a"
cp "$L/aarch64-apple-darwin/release/libtinyasr.a" "$SRC/include/tinyasr.h" "$OUT/macos/"
xcodebuild -create-xcframework -library "$OUT/dev/libtinyasr.a" -headers "$OUT/h" \
  -library "$OUT/sim/libtinyasr.a" -headers "$OUT/h" -output "$OUT/TinyASR.xcframework"
ls -la "$OUT/dev" "$OUT/sim" "$OUT/macos"; find "$OUT/TinyASR.xcframework" -maxdepth 3
