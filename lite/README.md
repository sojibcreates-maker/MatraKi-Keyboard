# MatraKi Keyboard Lite (Windows 7 / 8 / 8.1)

A small, separate build of MatraKi Keyboard for old Windows: Bangla typing in
every app through the same riti engine and layout files as the full app, a tiny
top bar, a tray icon and one settings window. Nothing else.

* Minimum: **Windows 7 SP1** (Qt 5.15 and Rust 1.77 std do not run on XP/Vista).
* x86 and x64; Qt 5.15.2 (MSVC 2019 binaries) + Rust **1.77.2** (last Rust
  whose std supports Windows 7; `lite/riti/Cargo.lock` pins crates that build
  with it) + app-local VC++ 2015-2022 runtime and UCRT forwarders.
* Built by `.github/workflows/build-win-lite.yml` only; the main build
  (`CMakeLists.txt`, `build-win-mac.yml`) does not include `lite/`.

| file | what |
| --- | --- |
| `src/LiteTyper.*` | word composition on riti (platform neutral, unit tested) |
| `src/LiteEngine.*` | low-level keyboard hook + SendInput (Windows) |
| `src/LiteBar.*`, `src/LitePopup.*`, `src/LiteSettings.*`, `src/LiteApp.*` | interface |
| `tools/prepare_data.py` | engine data without the layout pictures |
| `tools/check_win7.ps1` | CI check: no Windows 8+ imports / DLLs |
| `installer/matraki-lite.iss` | Inno Setup 6 installer (MinVersion 6.1sp1) |

Local (Linux) build for tests and screenshots:

```sh
cd src/engine/riti && cp ../../../lite/riti/Cargo.lock . && cargo build --release
python3 lite/tools/prepare_data.py data /tmp/litedata
cmake -S lite -B /tmp/bl -DLITE_RITI_LIB=$PWD/src/engine/riti/target/release/libriti.a -DLITE_TEST_DATA=/tmp/litedata
cmake --build /tmp/bl && /tmp/bl/lite-test /tmp/litedata
QT_QPA_PLATFORM=offscreen MATRAKI_LITE_SHOTS=/tmp/shots /tmp/bl/matraki-lite
```
