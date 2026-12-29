<!--
  MatraKi (মাত্রা-কী) — Free AI Bangla Keyboard for Windows, macOS, Linux & Android.
  Free, open-source Bangla / Bengali typing software: Avro-style phonetic, Probhat, National (Jatiya),
  Munir Optima, Borno and Avro Easy layouts on desktop; Phonetic, Probhat, Unijoy, Bijoy, National (Jatiya), InScript, Avro Easy, Borno, handwriting and English on Android.
  Website: https://sojibcreates-maker.github.io/MatraKi-Keyboard/
-->

<div align="center">

<img src="docs/logo.png" alt="MatraKi (মাত্রা-কী) logo — free AI Bangla keyboard for Windows, macOS, Linux and Android" width="120" height="120" />

# MatraKi — Free AI Bangla Keyboard for Windows, macOS, Linux & Android

### মাত্রা-কী — বাংলা কিবোর্ড · Type Smarter. Write Better.

[![Desktop Release](https://img.shields.io/github/v/release/sojibcreates-maker/MatraKi-Keyboard?label=Desktop&color=0ea5e9&style=for-the-badge)](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/latest)
[![Android APK](https://img.shields.io/badge/Android-v3.23%20APK-3DDC84?style=for-the-badge&logo=android&logoColor=white)](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/tag/android-v3.23)
[![Platforms](https://img.shields.io/badge/Platforms-Windows%20%7C%20macOS%20%7C%20Linux%20%7C%20Android-8b5cf6?style=for-the-badge)](#-download-matraki)
[![Auto-correct entries](https://img.shields.io/badge/Auto--correct-38%2C592%20entries-10b981?style=for-the-badge)](data/autocorrect.json)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-3b82f6?style=for-the-badge)](LICENSE)
[![Price: Free](https://img.shields.io/badge/Price-Free-C9A961?style=for-the-badge)](#-frequently-asked-questions-faq)

[**🌐 Website & Download Center**](https://sojibcreates-maker.github.io/MatraKi-Keyboard/) •
[**📥 Downloads**](#-download-matraki) •
[**📱 Android**](#-matraki-for-android--bangla-keyboard-apk) •
[**✨ Features**](#-key-features) •
[**⚡ Comparison**](#-matraki-vs-avro-and-bijoy-comparison) •
[**🚀 Install**](#-installation-guide) •
[**❓ FAQ**](#-frequently-asked-questions-faq)

</div>

---

## 🌟 What is MatraKi?

**MatraKi** (মাত্রা-কী) is a free, open-source **Bangla keyboard** and **Bangla typing software** for **Windows 10/11, macOS 11+, Linux and Android**. It is a modern **Avro phonetic alternative**: type `ami banglay gan gai` and get আমি বাংলায় গান গাই. If you learned on fixed layouts, MatraKi also includes **Probhat**, **National (Jatiya)**, **Munir Optima**, **Borno** and **Avro Easy** on desktop, and **Probhat**, **Unijoy** (Bijoy key positions, Unicode order), **Bijoy** (classic order: kar typed before the consonant), **National (Jatiya)**, **InScript**, **Avro Easy**, **Borno** and a **handwriting** pad on Android, plus **voice typing**, so this **Bengali keyboard** fits however you already type.

Under the hood, a Rust phonetic engine (`riti`), a C++17 language layer and the Harper grammar checker add what older Bangla keyboards lack: **38,592 auto-correct entries**, smart suffix inflection, verb conjugation, context-aware next-word prediction, Bangla Academy spelling fixes, and in-keyboard tools such as a live calculator, unit converter and text snippets. On Linux it runs natively through **Fcitx5 and IBus** on both **Wayland and X11**.

### বাংলায় পরিচিতি

**মাত্রা-কী** একটি সম্পূর্ণ বিনামূল্যের, ওপেন-সোর্স **বাংলা কিবোর্ড** — উইন্ডোজ, ম্যাকওএস, লিনাক্স ও অ্যান্ড্রয়েডের জন্য। এটি **অভ্র বিকল্প** হিসেবে ফনেটিক **বাংলা টাইপিং** সমর্থন করে (`ami banglay gan gai` → আমি বাংলায় গান গাই), পাশাপাশি প্রভাত, জাতীয়, মুনির অপটিমা, বর্ণমালা ও অভ্র ইজি লেআউট আছে; অ্যান্ড্রয়েডে ইউনিজয়, বিজয়, জাতীয়, ইনস্ক্রিপ্ট, অভ্র ইজি, হাতে লেখা আর ভয়েস টাইপিংও আছে।

- ৩৮,৫৯২টি অটো-কারেক্ট এন্ট্রি, পরের শব্দের পূর্বাভাস ও বাংলা একাডেমির প্রমিত বানান সংশোধন
- কিবোর্ডের ভেতরেই ক্যালকুলেটর (`=500*15%` → ৭৫), একক রূপান্তর (`=1bigha`), স্নিপেট (`!salam`) ও বাংলা তারিখ (`@today`, `1la` → ১লা)
- লিনাক্সে Fcitx5 / IBus, Wayland ও X11-এ নেটিভ সমর্থন
- ডেভেলপার: **মোঃ সজীব হোসেন** · লাইসেন্স: GPL-3.0

---

## 📥 Download MatraKi

Desktop **v1.2.0** · Android **v3.23** · all builds are free.

| OS / Distribution | Package Format | Architecture | Download Link |
| :--- | :--- | :--- | :--- |
| **Android 7.0+** | **Android APK (`.apk`)** | **Universal** (no native libs) | [**MatraKi-Keyboard-v3.23.apk**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/android-v3.23/MatraKi-Keyboard-v3.23.apk) · [release page](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/tag/android-v3.23) |
| **Windows 10 / 11** | **Windows Setup Installer (`.exe`)** | **64-bit** (x86_64) | [**MatraKi-Keyboard-1.2.0-windows-setup.exe**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-windows-setup.exe) |
| **Windows 10 / 11** | **Windows Portable (`.zip`)** | **64-bit** (x86_64) | [**MatraKi-Keyboard-1.2.0-windows-x86_64.zip**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-windows-x86_64.zip) |
| **macOS 11+ (InputMethodKit)** | **macOS Disk Image (`.dmg`)** | **Apple Silicon** | [**MatraKi-Keyboard-1.2.0-macos.dmg**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-macos.dmg) |
| **Ubuntu / Debian / Deepin / Mint / Pop!_OS** | **Native Debian Package (`.deb`)** | **64-bit** (amd64) | [**matraki-keyboard_1.2.0_amd64.deb**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/matraki-keyboard_1.2.0_amd64.deb) |
| **Ubuntu / Debian / Deepin / Mint / Pop!_OS** | **Native Debian Package (`.deb`)** | **32-bit** (i386) | [**matraki-keyboard_1.2.0_i386.deb**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/matraki-keyboard_1.2.0_i386.deb) |
| **Universal Linux (Any Distro)** | **Standalone AppImage (`.AppImage`)** | **64-bit** (x86_64) | [**MatraKi-Keyboard-1.2.0-x86_64.AppImage**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-x86_64.AppImage) |
| **Universal Linux (Any Distro)** | **Standalone AppImage (`.AppImage`)** | **32-bit** (i386) | [**MatraKi-Keyboard-1.2.0-i386.AppImage**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-i386.AppImage) |
| **Fedora / RHEL / openSUSE / CentOS** | **RPM Package (`.rpm`)** | **64-bit** (x86_64) | [**matraki-keyboard-1.2.0-1.x86_64.rpm**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/matraki-keyboard-1.2.0-1.x86_64.rpm) |
| **Arch Linux / Manjaro / Generic Portable** | **Portable Tarball (`.tar.gz`)** | **64-bit** (x86_64) | [**MatraKi-Keyboard-1.2.0-linux-x86_64.tar.gz**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-linux-x86_64.tar.gz) |
| **Arch Linux / Manjaro / Generic Portable** | **Portable Tarball (`.tar.gz`)** | **32-bit** (i386) | [**MatraKi-Keyboard-1.2.0-linux-i386.tar.gz**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-linux-i386.tar.gz) |
| **Universal Linux Source** | **Tarball (`.tar.gz`)** | **Source** | [**matraki-keyboard-1.2.0.tar.gz**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/matraki-keyboard-1.2.0.tar.gz) |
| **Pre-compiled Standalone Binary** | **ELF Executable** | **x86_64** | [**matraki-gui**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/matraki-gui) |
| **Pre-compiled Fcitx5 Shared Library** | **Shared Object (`.so`)** | **x86_64** | [**matraki.so**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/matraki.so) |

---

## 🖼️ Screenshots (Windows, v1.5.1)

Real screenshots of MatraKi Keyboard 1.5.1 installed on Windows (100 % scaling, light theme), taken by the [`windows-screenshots`](.github/workflows/windows-screenshots.yml) workflow.

**Floating toolbar** — logo menu, **বাং / EN** language button, layout picker, mic, settings:

![MatraKi Bangla keyboard toolbar on Windows in Bangla mode with the বাং button, Avro Phonetic layout picker, mic and settings](docs/screenshots/windows/toolbar.png)
![MatraKi toolbar switched to English mode with the EN button](docs/screenshots/windows/toolbar-en.png)

| Clickable suggestion window (Tiro Bangla) | `!` snippets in the suggestion window |
| :---: | :---: |
| ![MatraKi Avro phonetic suggestion window on Windows showing ভালোবাসি, ভালবাসি and valobashi, first suggestion highlighted](docs/screenshots/windows/candidate-popup.png) | ![MatraKi suggestion window listing Bangla greeting snippets such as !salam and !olikum](docs/screenshots/windows/candidate-popup-snippets.png) |

| Clipboard history (Ctrl+Alt+V) | Emoji & Bangla symbols (Ctrl+Alt+E) |
| :---: | :---: |
| ![MatraKi clipboard history panel on Windows with recent Bangla copies, search, pin and clear buttons](docs/screenshots/windows/clipboard-history.png) | ![MatraKi emoji and Bangla symbols picker with taka sign, dari and Bangla digits](docs/screenshots/windows/emoji.png) |

| Keyboard shortcuts sheet (Ctrl+Alt+K) | First-run guide |
| :---: | :---: |
| ![MatraKi searchable keyboard shortcuts sheet in Bangla on Windows](docs/screenshots/windows/shortcuts.png) | ![MatraKi first-run welcome guide listing the main Bangla keyboard shortcuts](docs/screenshots/windows/welcome.png) |

| Settings | About |
| :---: | :---: |
| ![MatraKi Bangla keyboard Settings window on Windows, light Fluent design, smart typing and layout options](docs/screenshots/windows/settings-light.png) | ![MatraKi About window showing version 1.5.1 and dictionary statistics](docs/screenshots/windows/about.png) |

| Software update (up to date) | Voice typing pill (Ctrl+Shift+Space) |
| :---: | :---: |
| ![MatraKi software update dialog saying version 1.5.1 is up to date, with release notes in Bangla](docs/screenshots/windows/update.png) | ![MatraKi voice typing pill listening for Bangla speech at the cursor](docs/screenshots/windows/voice-pill.png) |

| Logo menu | Layout picker | Tray menu |
| :---: | :---: | :---: |
| ![MatraKi logo menu with About, Harper grammar check, voice typing, clipboard history and update check](docs/screenshots/windows/logo-menu.png) | ![MatraKi keyboard layout picker with Avro Phonetic, Probhat, National, Borno and Munir Optima](docs/screenshots/windows/layout-menu.png) | ![MatraKi system tray menu with Bangla typing toggle, voice typing and settings](docs/screenshots/windows/tray-menu.png) |

Voice typing asks once before it is turned on:

![MatraKi voice typing consent dialog explaining that audio is sent to Google speech recognition only while the mic is on](docs/screenshots/windows/voice-consent.png)

---

## 📱 MatraKi for Android — Bangla Keyboard APK

**MatraKi for Android v3.23** is the free **Bangla keyboard for Android** (Android 7.0+), installed as an APK.

**[⬇ Download MatraKi-Keyboard-v3.23.apk](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/android-v3.23/MatraKi-Keyboard-v3.23.apk)** · [Release notes](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/tag/android-v3.23) · [Android README](android/README.md) · [Changelog](android/CHANGELOG.md)

**Layouts:** Phonetic (Avro-style) · Probhat · Unijoy · Bijoy (classic) · National (Jatiya) · InScript · Avro Easy · Borno · Handwriting (হাতে লেখা) · English (QWERTY). Turn them on in Settings › Layouts; long-press the space bar to switch.

**Features:**
- **New in v3.23:** a **bigger, smarter on-device AI model** (about 2× larger: 9.35 M parameters, 9.6 MB asset, still offline and private): next-word top-3 for chat Bangla 19.5 % → 23.5 %, web 19.2 % → 22.6 %, Wikipedia 25.3 % → 28.0 %, English 26.0 % → 27.8 %; word completion after two letters better everywhere (chat 42.8 % → 45.1 %). Suggestions take about 25–32 ms instead of 14–16 ms on the test machine; the APK is about 13.7 MB. Details in [android/ai/MODEL.md](android/ai/MODEL.md).
- **v3.22:** a better on-device AI model (more training; sharper next-word and completion suggestions for chat and web Bangla, same size and speed).
- **New in v3.21:** **AI rewrite** in the translate panel («রিরাইট»: polite, shorter, formal, friendly, fix Bangla spelling, English polish; preview, then «বসান» or «বাতিল»); **emoji suggestions** for about 400 Bangla and English words (খুশি 😊, ঈদ 🌙, ধন্যবাদ 🙏, also inflected forms, offline); **private mode** (automatic in password and «no learning» fields, or from long-press space: nothing learned, saved or sent; a small lock on the logo); **backup & restore** to one `.matraki` file through the system file picker (no permission; merge or replace; Groq key only if you tick it); **currency conversion** in the = calculator (`=100 qar`, `=100qar to bdt`, `=1000 taka in sar`; 12 currencies, cached rates with their date offline); keyboard **height 80–130 %** with a live preview and a **split keyboard** on wide screens; **cursor & edit** panel (arrows, start/end, select word/all, copy, cut, paste, undo/redo); **offline Bangla voice** with the phone's own on-device recognizer when Google's Bangla pack is installed (Settings › Voice shows the state and starts the download). Same 6 permissions.
- **v3.20:** the «How to use» tour now responds to every tap (tabs, numbers, buttons, cards and the spotlight; also with TalkBack); voice typing writes **ChatGPT, Gemini, Claude, Copilot, Grok, DeepSeek, Perplexity, Meta AI, Midjourney, YouTube, WhatsApp** correctly (English spelling or Bangla script, plus your own word list in Settings › Voice); a **redesigned clipboard** (clean cards, pinned on top, link / number / code / email tags, search, swipe to delete with undo, long-press to pin, confirm before clearing, auto-delete time); faster key-press feedback; **@name / @phone / @email / @addr** quick insert, shortcuts without «!», one-tap restore of a word deleted by swipe, and an off switch for fancy letters.
- **New in v3.19:** the «কীভাবে ব্যবহার করবেন» (How to use) page is now a **keyboard tour**: a big drawn keyboard with gold numbered hotspots on the 6 toolbar buttons, a spotlight step-through, the gestures (cursor, layout picker, delete, swipe-up, language key, glide) animated on the keys, smart typing examples (=500*15%, amount in words, a live @today date, !salam, OTP, number pad) and a search over every feature. Every tip now matches the current keyboard; the keyboard itself is unchanged.
- **New in v3.18:** a new, twice-as-large **on-device MatraKi AI** (4.96 M parameters, 8,000-piece tokenizer, still offline and private) trained on Bangla web text and everyday conversation as well as Wikipedia: next-word predictions for chat-style Bangla are right far more often (top-3 11.4 % → 18.4 %, web text 12.0 % → 18.8 %) and word completion after two letters improves everywhere (chat 33.4 % → 41.8 %). Details and honest numbers in [android/ai/MODEL.md](android/ai/MODEL.md). The APK is about 9.2 MB; everything else is unchanged.
- **v3.17:** a **premium, light redesign of the whole app** (ivory pages, white cards with warm hairlines, champagne-gold buttons, toggles, sliders and pickers, big headers, grouped settings, drawn line icons) and a new **first-open intro** (frosted-glass card, gold headlines, a soft gold shine); an option to let the app take the **keyboard theme's colours** (Settings › Themes, off by default); **key-press animations that are actually visible** (the effect plays out after you lift your finger, with a live preview); five **Qatar themes** (flag, Doha night, desert sunset, 18 December National Day, pearls and sea; 60 themes in total) and an **Arabic layout** (standard Arabic 101, harakat and hamza on shift / long-press, off by default). The keyboard itself, permissions and the toolbar are unchanged.
- **v3.16:** fixed a crash when tapping «⋯» on the emoji row (panels now open safely and log any error to the crash log instead of closing the keyboard); new **Liberation War 1971** themes (red sun over paddy, the Eternal Flame, the Martyred Intellectuals Memorial, a 16 December victory map — no people), **Minimal** themes (Paper, Mono, Mono Dark, Slate, Stone, Sage, Mist, Pure Black, Pure White) and **Love** themes (Hearts, Roses, Pink Glow, Love Line); light **key-press animations** (Ripple, Pop, Glow, Sparkle, ≤ 150 ms, off with the system animation scale) and an optional slide-up on open; no popup on language switch; the first-open intro is all Bangla.
- **v3.15:** **themes in sections** with live previews and 21 new procedurally drawn themes — modern (Aurora, Sunset, Ocean, Neon, Nord, Frost, Blossom), **Bangladesh national days** (Ekushe · Shaheed Minar, Independence Day · National Memorial, Victory Day), **festivals** (Pohela Boishakh, Falgun, Monsoon, Nabanna, Shakrain) and **Islamic festivals** (Eid ul-Fitr, Eid ul-Adha, Ramadan, Shab-e-Barat · Qadr, Eid-e-Milad, Hijri New Year); the **photo theme** no longer changes the keyboard height (cropped to fit, EXIF-upright, top/middle/bottom, soft blur); a first-open **intro slideshow**; a bold, filled **number row**; a sideways-scrolling **emoji row** and new emoji collections (funny, feelings, love, Bangladesh, festivals & Eid)
- **v3.14:** adjustable **key spacing** (horizontal 0–10 dp and vertical 0–14 dp, live while you move the slider, Settings › Themes › Keyboard look), a compact **emoji panel** with only the 158 most popular emoji (your recent and most-used first), and a lighter keyboard: layouts built once per session, no needless redraw when it opens, no allocations on key moves and glide, smaller APK.
- **v3.13:** **MatraKi AI (মাত্রাকি এআই)** — a small language model that runs on the phone, offline and private: next-word prediction, word completion and 2–3 word phrase suggestions, better voice and spell-check picks, and personal learning that never leaves the phone ([how it was built](android/ai/MODEL.md)). Much faster start-up (memory-mapped binary dictionaries), suggestions computed off the UI thread, cached keyboard drawing, typing latency in Typing stats.
- **v3.12:** live voice typing that writes into the field as you speak and keeps listening through pauses (long dictation), voice commands («দাঁড়ি», «কমা», «প্রশ্নবোধক», «নতুন লাইন», «মুছে ফেলো» / full stop, comma, new line, delete that) and automatic । / ? at the end, offline Bijoy ⇄ Unicode and সাধু ⇄ চলিত converters, Bangla spell check in the suggestion bar, one-tap Bangla date with বঙ্গাব্দ, ১২৩ ⇄ 123, a floating keyboard, a local crash log and a [privacy page](https://sojibcreates-maker.github.io/MatraKi-Keyboard/privacy.html).
- **v3.11:** more accurate voice (best of 5 Google alternatives, AI cleanup with your context and words, Bangla digits), proximity-aware English autocorrect with contractions and i → I, up to 8 suggestions with next-word predictions that learn your word pairs, emoji organised into Unicode categories with a tab bar, Probhat checked against the standard with long-press conjuncts, faster dictionaries.
- **New in v3.10:** hybrid voice: Bangla uses your phone's own Google voice right inside the keyboard (live text, far more accurate), then AI cleanup adds । ? and commas and applies self-corrections; English keeps Whisper AI. New default engine «Smart» (Settings › Voice: Smart / Phone voice only / Whisper only)
- **v3.9:** built-in Whisper AI voice, no setup: the mic works right away with no key; your own Groq key is optional, and the phone's voice takes over if Whisper is busy
- **v3.8:** Whisper AI voice typing (OpenAI Whisper on Groq): records inside the keyboard with a live level meter, accurate Bangla and English, and AI cleanup that drops fillers, applies self-corrections and fixes punctuation without translating
- **v3.7:** National (Jatiya), Bijoy, InScript and Avro Easy layouts; a handwriting pad (write Bangla or English with your finger, recognized online); voice typing from the toolbar mic with Wispr-Flow-style cleanup (drops um/uh, adds । or .)
- Glide typing, next-word prediction and spelling fixes; learns the words you type
- Emoji with search and Bangladesh phrase packs, plus kaomoji
- Clipboard history with pins
- One-hand mode
- Translate Bangla ⇄ English (needs internet) and Banglish → Bangla convert
- Smart tools: `=` math & units, `!` snippets, `@today` Bangla and Hijri date, `500tk`, taka in words, `1la` → ১লা
- 17+ themes plus a custom/photo theme
- Incognito mode, OTP chip and a number pad for phone/number fields
- Backup & restore, and a bilingual Bangla/English settings app

**Install:** open the APK on your phone, allow *Install unknown apps* if asked (Play Protect may warn because the app is sideloaded — tap *Install anyway*), then open MatraKi, enable it and select it as your keyboard.

---

## ⚡ MatraKi vs Avro and Bijoy (Comparison)

| Capability / Feature | Traditional Avro | Bijoy / Fixed Only | **MatraKi v1.2.0 (Onyx AI Edition)** |
| :--- | :---: | :---: | :---: |
| **Platforms** | Windows (Linux via IBus) | Windows / macOS | **✅ Windows, macOS, Linux & Android** |
| **Linux Wayland & X11 Native Support** | ❌ (Laggy / Emulated) | ❌ | **✅ Native via Fcitx5 & IBus** |
| **Auto-correct Dictionary** | ~2,500 words | 0 words | **✅ 38,592 auto-correct entries** |
| **Smart Suffix Inflection Stemmer** | ❌ | ❌ | **✅ Yes (`-গুলো`, `-দের`, `-টা`, `-টি`, `-কে`, `-তে`)** |
| **Context-Aware Next-Word Prediction** | ❌ | ❌ | **✅ Yes (140+ bigram contexts, `Tab` to accept)** |
| **Subject-Verb Concordance Ranking** | ❌ | ❌ | **✅ Yes (`আমি করব`, `তুমি করবে`, `আপনি করবেন`)** |
| **Bangla Academy Spelling Auto-Fix** | ❌ | ❌ | **✅ Yes (ণ-ত্ব, ষ-ত্ব, প্রমিত বানান সংশোধন)** |
| **Live Math Calculator in Keyboard (`=`)** | ❌ | ❌ | **✅ Yes (`=500*15%` → `৭৫` / `পঁচাত্তর`)** |
| **Live Unit Converter (`=`)** | ❌ | ❌ | **✅ Yes (`=10km`, `=5kg`, `=100c`, `=1bigha`)** |
| **Instant Arabic & Bangla Snippets (`!`)** | ❌ | ❌ | **✅ Yes (`!salam`, `!bismillah`, `!shokal`, `!eid`)** |
| **All 31 Bengali Date Ordinals (`1la`..`31she`)** | ❌ | ❌ | **✅ Yes (১লা, ২১শে, ২৬শে, ৩১শে)** |
| **Double Space to Dari (`। `)** | ❌ | ❌ | **✅ Yes** |
| **Price** | Free | Commercial (Bijoy) | **✅ Free & open source (GPL-3.0)** |

---

## ✨ Key Features

### 1. 🧠 AI Language Intelligence
- **38,592 auto-correct entries** (`data/autocorrect.json`): everyday conversation, tech, administration, literature and news vocabulary, plus common typo rules.
- **Smart suffix stemmer (বিভক্তি বিশ্লেষক):** detects root words and attaches suffixes (`-গুলো`, `-গুলা`, `-দের`, `-দেরকে`, `-টা`, `-টি`, `-টাকে`, `-টার`, `-টির`, `-কে`, `-তে`, `-ের`), recognising over **225,000 inflected Bengali word forms**.
- **1,021 regular verb conjugations:** tense and aspect variations (`korchi`, `korechi`, `korlam`, `korbo`, `rekhechi`, `likhechi`, `shikhbo`).
- **Subject-verb concordance:** re-ranks candidates by the subject pronoun (typing *korbo* after *আমি* ranks করব first).
- **Bangla Academy standard spelling:** `সান্তনা` → `সান্ত্বনা`, `ইতিমধ্যে` → `ইতোমধ্যে`, `পুরষ্কার` → `পুরস্কার`, `শারিরীক` → `শারীরিক`, `সমীচিন` → `সমীচীন`.
- **Harper grammar checker** for contextual grammar suggestions.

### 2. ⚡ In-Keyboard Productivity Tools
- **Live calculator (`=`):** `=1200*15%` or `=(50+25)*4` returns Bengali numerals, English digits or written Bengali words.
- **Unit converter (`=`):** distance (`=10km`, `=5mile`), weight (`=5kg`, `=2lb`), temperature (`=100c`, `=98.6f`) and land area (`=1bigha`, `=5katha`, `=10shotok`, `=2acre`).
- **Snippets (`!`):** `!salam`, `!olikum`, `!bismillah`, `!alham`, `!insha`, `!shokal`, `!rat`, `!eid`, `!jumma`, `!brb`, `!meeting` and more (131 built in).
- **Bangla dates & currency:** `@today` for today's Bengali date, `1la` → ১লা, `21she` → ২১শে, `500tk` → ৫০০ টাকা / ৳৫০০ / পাঁচ শত টাকা.
- **Emoji (`:`):** `:smile`, `:laugh`, `:love`, `:fire`, `:bd`, `:dua`, `:pray`, `:rose`, `:coffee`.

### 3. ⌨️ Layouts
- **Desktop:** Avro Phonetic (AI enhanced), Probhat, National (Jatiya), Munir Optima, Borno, Avro Easy.
- **Android:** Phonetic (Avro-style), Probhat, Unijoy, Bijoy, National (Jatiya), InScript, Avro Easy, Borno, Handwriting, English; plus voice typing.

---

## ⌨️ Smart Shortcuts & Cheat Sheet

| Trigger / Shortcut | Action | Example |
| :--- | :--- | :--- |
| **`Ctrl + Space`** | **Toggle Bangla ⟷ English** | Switch between English and Bangla phonetic mode |
| **`Double Space`** | **Bengali Dari (`। `)** | Pressing `Space` twice quickly commits **`। `** |
| **`Tab`** | **Accept Next-Word Prediction** | Accepts the highlighted prediction |
| **`1` – `9`** | **Instant Candidate Selection** | Commits candidates numbered 1 through 9 |
| **`=500*15%`** | **Math Calculator** | Commits **`৭৫`** or **`পঁচাত্তর`** |
| **`=10km`** | **Unit Converter** | Commits **`৬.২১ মাইল`** or **`১০০০০ মিটার`** |
| **`!salam`** | **Islamic / Chat Snippet** | Commits **`আসসালামু আলাইকুম ওয়া রাহমাতুল্লাহি ওয়া বারাকাতুহু`** |
| **`@today`** | **Live Bengali Date** | Commits today's formatted Bengali date |
| **`:smile`** | **Emoji Insert** | Inserts **`😊`** |

---

## 🚀 Installation Guide

### Windows 10 / 11
1. Download **[MatraKi-Keyboard-1.2.0-windows-setup.exe](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-windows-setup.exe)** (or the portable `.zip` and extract it).
2. Run the installer and start MatraKi. It works system-wide; press `Ctrl + Space` to switch between Bangla and English.

### macOS 11+
1. Download **[MatraKi-Keyboard-1.2.0-macos.dmg](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-macos.dmg)** and open it.
2. Install MatraKi as an input method, then add it under **System Settings → Keyboard → Input Sources**.

### Android 7.0+
See [MatraKi for Android](#-matraki-for-android--bangla-keyboard-apk) above.

### Linux Option 1: Debian / Ubuntu / Linux Mint / Deepin (`.deb`)
```bash
# Download the .deb package
wget https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/matraki-keyboard_1.2.0_amd64.deb

# Install with apt
sudo apt install -y ./matraki-keyboard_1.2.0_amd64.deb
```

### Linux Option 2: Standalone Portable AppImage (All Linux Distros)
```bash
wget https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-x86_64.AppImage
chmod +x MatraKi-Keyboard-1.2.0-x86_64.AppImage
./MatraKi-Keyboard-1.2.0-x86_64.AppImage
```

### Linux Option 3: Fedora / RHEL / CentOS / openSUSE (`.rpm`)
```bash
sudo rpm -i https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/matraki-keyboard-1.2.0-1.x86_64.rpm
```

### Linux Option 4: Arch Linux & Generic Portable Tarball (`.tar.gz`)
1. Download **[MatraKi-Keyboard-1.2.0-linux-x86_64.tar.gz](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.2.0/MatraKi-Keyboard-1.2.0-linux-x86_64.tar.gz)**.
2. Extract and run:
```bash
tar -xzf MatraKi-Keyboard-1.2.0-linux-x86_64.tar.gz
cd MatraKi-Keyboard-1.2.0-linux-x86_64
./matraki-gui
```

### Linux Option 5: Build from Source
```bash
git clone https://github.com/sojibcreates-maker/MatraKi-Keyboard.git
cd MatraKi-Keyboard
chmod +x install.sh
./install.sh
```

### Android: Build from Source
The Android app is in [`android/`](android/) (Kotlin, no AndroidX, minSdk 24, targetSdk 34). You need JDK 17, the Android SDK 34 (build-tools 34.0.0) and Gradle 8.x.
```bash
git clone https://github.com/sojibcreates-maker/MatraKi-Keyboard.git
cd MatraKi-Keyboard/android
echo "sdk.dir=/path/to/Android/sdk" > local.properties
gradle :app:assembleDebug        # → app/build/outputs/apk/debug/app-debug.apk
gradle :app:testDebugUnitTest    # unit tests (Bijoy, সাধু-চলিত, spell check, voice commands, typing engine)
```
A signed release needs your own keystore in a gitignored `android/keystore.properties` (see [android/README.md](android/README.md#বিল্ড--build-from-source)). Whisper voice optionally uses a Groq key from a gitignored `android/secrets/groq.key`; without it the build simply uses the phone's voice. No secrets are in the repository.

---

## 🔄 Keeping MatraKi Updated

Open **Settings → About & Support → Check Now**, or choose **আপডেট চেক করুন** from the MatraKi logo menu. When a newer release is published, the dialog downloads the matching package inside the app, shows live progress, installs it and restarts MatraKi automatically.

- **AppImage:** the running AppImage is replaced in place.
- **Portable / user-local install:** the new binary and any missing AI data files are installed without a password.
- **System `.deb` / `.rpm` install:** the package manager asks for administrator permission once.
- Automatic update checks run at startup and every 4 hours; this can be disabled in Settings.

---

## ❓ Frequently Asked Questions (FAQ)

<details>
<summary><b>Is MatraKi free?</b></summary>
Yes. MatraKi is 100% free and open source under the GNU GPL-3.0 license, on every platform. Donations through <a href="https://www.supportkori.com/sojib">SupportKori</a> are optional.
</details>

<details>
<summary><b>Is MatraKi a good Avro alternative?</b></summary>
Yes. MatraKi's phonetic layout follows Avro-style typing (<code>ami banglay gan gai</code> → আমি বাংলায় গান গাই), and adds auto-correct, next-word prediction, spelling fixes and in-keyboard tools. Fixed layouts (Probhat, National, Munir Optima, Borno, Avro Easy) are included too.
</details>

<details>
<summary><b>Does MatraKi work on Windows?</b></summary>
Yes. Windows 10 and 11 (64-bit) are supported with a setup installer (<code>.exe</code>) or a portable <code>.zip</code>. MatraKi works system-wide; press <code>Ctrl + Space</code> to switch between Bangla and English.
</details>

<details>
<summary><b>Does MatraKi work on macOS?</b></summary>
Yes. MatraKi for macOS 11+ (Apple Silicon) is a native InputMethodKit input method shipped as a <code>.dmg</code>. After installing, add it under System Settings → Keyboard → Input Sources.
</details>

<details>
<summary><b>Is there an Android version?</b></summary>
Yes. <a href="https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/android-v3.23/MatraKi-Keyboard-v3.23.apk">MatraKi for Android v3.23</a> (Android 7.0+) has Phonetic, Probhat, Unijoy, Bijoy, National (Jatiya), InScript, Avro Easy, Borno, handwriting and English layouts, Google + Whisper AI voice typing, glide typing and next-word prediction. It installs as an APK; Play Protect may warn because it is sideloaded.
</details>

<details>
<summary><b>Can I type with the Bijoy layout?</b></summary>
Yes. On Android (v3.7+) there is a Bijoy layout with the classic typing order (ি ে ৈ before the consonant, র্ after it, g + kar for vowels), and a Unijoy layout with the same keys in Unicode order. On desktop, the fixed layouts are Probhat, National (Jatiya), Munir Optima, Borno and Avro Easy.
</details>

<details>
<summary><b>How do I switch between English and Bangla?</b></summary>
On desktop, press <code>Ctrl + Space</code> (or set your preferred Fcitx5 hotkey on Linux). You can also click the floating MatraKi TopBar pill. On Android, long-press the space bar.
</details>

<details>
<summary><b>Does MatraKi work on Wayland?</b></summary>
Yes. MatraKi uses the native Fcitx5 input method protocol, with first-class support on Wayland desktops (GNOME, KDE Plasma, Deepin, Hyprland, Sway) as well as X11. IBus is supported too.
</details>

<details>
<summary><b>Can I add my own words and shortcuts?</b></summary>
Yes. Open the MatraKi Settings dialog and click <b>Dictionary</b> (Auto-Correct) to search all 38,592 entries and add custom phonetic patterns with live preview. On Linux, custom snippets can also be added to <code>~/.local/share/matraki-keyboard/snippets.json</code>.
</details>

<details>
<summary><b>Which keyboard layouts are supported?</b></summary>
<ul>
  <li><b>Desktop:</b> Avro Phonetic (AI enhanced), Probhat, National (Jatiya), Munir Optima, Borno, Avro Easy</li>
  <li><b>Android:</b> Phonetic (Avro-style), Probhat, Unijoy, Bijoy, National (Jatiya), InScript, Avro Easy, Borno, Handwriting, English</li>
</ul>
</details>

---

## 👨‍💻 Developer

- **Lead Developer & Maintainer:** **Md Sojib Hossain** (মোঃ সজীব হোসেন)
- **Facebook:** [facebook.com/hossain.sojibs](https://www.facebook.com/hossain.sojibs)
- **Website:** [sojibcreates-maker.github.io/MatraKi-Keyboard](https://sojibcreates-maker.github.io/MatraKi-Keyboard/)
- **Contributing:** see [CONTRIBUTING.md](CONTRIBUTING.md) and [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md)

---

## 💖 Support the Project

MatraKi is free and open source. If it makes your daily Bangla typing easier, please consider supporting development:

👉 **[Support & Donate via SupportKori](https://www.supportkori.com/sojib)**

Give this repository a **⭐ Star** to help more people find a modern Bangla keyboard.

---

## 📄 License

MatraKi is released under the **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)**. This applies to the desktop apps and the Android app in [`android/`](android/): you may use, study, share and modify it, and changed versions you distribute must stay under GPL-3.0 with their source. Privacy: [what stays on the phone and what goes out](https://sojibcreates-maker.github.io/MatraKi-Keyboard/privacy.html).
