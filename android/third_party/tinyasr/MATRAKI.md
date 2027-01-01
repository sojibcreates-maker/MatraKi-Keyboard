# tinyasr (vendored)

Source: https://github.com/dkaraush/tinyasr at commit 388ffb2eb7d3ba39d9c6b39272f2d6a47b1dc454 (2027-01-01),
Apache License 2.0 (LICENSE). Only `src/`, `include/`, `Cargo.toml` and `LICENSE` are copied; the models are NOT in
this repository and NOT in the APK: the app downloads the Bangla model on first offline use (see
android/app/src/main/java/com/sojib/matraki/TinyAsr.kt, `TinyModel`).

Local change: `Cargo.toml` `crate-type = ["rlib"]` (upstream also builds a staticlib), so the JNI wrapper
`android/asr` links it as a normal Rust dependency.

Models: https://huggingface.co/TelegramMessenger/TinyASR (revision 0b8ad96c026b90e3d47e20fa2b3d7b0c87a68239),
Apache-2.0; trained primarily on YODAS v3 (ESPnet, CC BY 3.0). Voice activity detection: Silero VAD (MIT).
