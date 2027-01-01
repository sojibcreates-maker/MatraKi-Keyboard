`asrtest.wav`: 16 kHz mono 16-bit, 10.9 s — the app's own intro narration (assets/voice/intro_01_welcome.ogg, Md Sojib
Hossain's voice), converted with ffmpeg. Used by CI to check offline voice end to end:
`cargo run --release --example transcribe -- bn.tzf silero_vad.onnx testdata/asrtest.wav` on the build host, and
AsrSelfTestActivity on the emulator (android-smoke.yml). Expected text (tinyasr 388ffb2, bn model):
«আসসালামু আলাইকুম মাত্রাকিতে আপনাকে স্বাগতম বাংলা আর ইংরেজিতে দ্রুত সুন্দর করে লেখার কিবোর্ড আপনার লেখা থাকবে শুধু আপনার ফোনেই।»
