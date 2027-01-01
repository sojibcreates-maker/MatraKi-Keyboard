# tinyasr in MatraKi for iOS

- Source: https://github.com/dkaraush/tinyasr at commit 388ffb2eb7d3ba39d9c6b39272f2d6a47b1dc454 (library version 10),
  Apache License 2.0 (LICENSE here, also shipped in the app as tinyasr-LICENSE.txt).
- Built in CI only (`ios/ci/build_tinyasr.sh`): `cargo build --release --features c-api` for aarch64-apple-ios,
  aarch64-apple-ios-sim + x86_64-apple-ios (lipo'd) and aarch64-apple-darwin (smoke test), packed as
  `ios/Vendor/TinyASR.xcframework` (static, with include/tinyasr.h + this module.modulemap → `import TinyASRC`).
  Linked into the container app only, never into the keyboard extension (~60 MB memory limit, no microphone).
- Model (not in the app, downloaded on demand from Hugging Face TelegramMessenger/TinyASR at revision
  0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239, size + SHA-256 pinned in MatraKiCore/OfflineASR.swift):
  models/bn.tzf.gz (35,834,382 B → bn.tzf 40,115,488 B) and models/silero_vad.onnx.gz (1,936,861 B → 2,204,103 B).
- Attribution: tinyasr and its models, Apache-2.0; models trained mainly on YODAS v3 (ESPnet, CC BY 3.0,
  https://huggingface.co/datasets/espnet/yodas3); voice activity detection: Silero VAD (MIT,
  https://github.com/snakers4/silero-vad).
