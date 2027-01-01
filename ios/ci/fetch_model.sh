#!/bin/bash
# Downloads the pinned Bangla model + Silero VAD (the same URLs/SHA-256 as MatraKiCore/OfflineASR.swift), checks and
# unpacks them into $1 (used by the macOS smoke test in CI).
set -euo pipefail
D="$1"; mkdir -p "$D"
B=https://huggingface.co/TelegramMessenger/TinyASR/resolve/0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239/models
get() { # name gzsha sha
  curl -sSfL --retry 4 -o "$D/$1.gz" "$B/$1.gz"
  echo "$2  $D/$1.gz" | shasum -a 256 -c -
  gunzip -f "$D/$1.gz"
  echo "$3  $D/$1" | shasum -a 256 -c -
}
get bn.tzf acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791 4ffebaba81f6b29ea4a17e36c7027469b582ef53bd813c640176db3418bb8d04
get silero_vad.onnx 4f4fd094f7d05a852d037c5c190c91fd2c0b87047f4f788da63ad7322e7fbc13 f6f4407b41e05e277e7f5cfd9b9ae957b1dfe763c6076a934734c0b448e09b31
ls -la "$D"
