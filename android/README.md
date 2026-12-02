# MatraKi (মাত্রা-কী) — Free Bangla Keyboard for Android (v3.5)

**MatraKi for Android** is a free, open-source **Bangla keyboard for Android** and the mobile companion to the MatraKi desktop keyboard for Windows, macOS and Linux. Type Bangla and English with an Avro-style phonetic layout, Probhat, Unijoy (Bijoy-style key positions) or Borno, with glide typing, next-word prediction and spelling fixes. It installs as a **Bengali keyboard APK** — no Play Store account needed.

মাত্রা-কী অ্যান্ড্রয়েড — বাংলা ও ইংরেজি লেখার জন্য দ্রুত, স্মার্ট ও বিনামূল্যের **বাংলা কিবোর্ড**। ফনেটিক (অভ্রের মতো), প্রভাত, ইউনিজয় ও বর্ণমালা লেআউটে **বাংলা টাইপিং** করুন — গ্লাইড টাইপিং, পরের শব্দের পূর্বাভাস ও বানান সংশোধনসহ।

[![Download APK](https://img.shields.io/badge/Download-APK%20v3.5-C9A961?style=for-the-badge&logo=android&logoColor=white)](https://github.com/sojibcreates-maker/MatraKi-Keyboard/raw/main/android/release/MatraKi-Keyboard-v3.5.apk)
[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#install--ইনস্টল)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-3b82f6?style=for-the-badge)](../LICENSE)

## ⬇ Download the Bengali Keyboard APK

| Version | File | Requirement | Link |
| :--- | :--- | :--- | :--- |
| **v3.5** (latest) | `MatraKi-Keyboard-v3.5.apk` | Android 7.0+ (API 24) | [**Direct APK download**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/raw/main/android/release/MatraKi-Keyboard-v3.5.apk) · [Release page](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/tag/android-v3.5) |

Free · open source (GPL-3.0).

## লেআউট / Layouts
- **ফনেটিক (Phonetic, Avro-style)** — `ami banglay gan gai` → আমি বাংলায় গান গাই
- **প্রভাত (Probhat)**
- **ইউনিজয় (Unijoy)** — Bijoy-style key positions, Unicode output
- **বর্ণমালা (Borno)**
- **English (QWERTY)**

স্পেস বারে লং-প্রেস করে লেআউট বদলান। / Long-press the space bar to pick a layout.

## বৈশিষ্ট্য / Features
- **Glide typing** and swipe-up for corner numbers/symbols — গ্লাইড টাইপিং
- **Word suggestions & next-word prediction** (Bangla + English), **spelling fixes**, and it **learns your words** — শব্দ সাজেশন, পূর্বাভাস ও বানান সংশোধন
- **Emoji** with search and Bangladesh phrase packs, plus **kaomoji** — ইমোজি ও কাওমোজি
- **Clipboard** history with pins and auto-expire — ক্লিপবোর্ড
- **One-hand mode** — এক হাতে টাইপিং
- **Translate** Bangla ⇄ English (needs internet) and **Banglish → Bangla** convert — অনুবাদ ও বাংলিশ রূপান্তর
- **Smart tools:** `=` math & unit conversion, `!` snippets, `@today` Bangla and Hijri date, `500tk` → ৫০০ টাকা, taka in words, `1la` → ১লা
- **17+ themes** (including Onyx) plus a custom/photo theme — থিম
- **Incognito mode**, **OTP chip**, **number pad** for phone/number fields
- **Backup & restore**, and a bilingual **Bangla/English settings app**
- **Offline:** everything except translate runs on the phone — অনুবাদ ছাড়া সব অফলাইনে

## What's new in v3.5
- Enter key shows an icon matching the field's action (send, search, go, next, done, new line).
- Redesigned Shift (caps-lock state) and Delete keys.
- Clipboard pin, unpin, close and clear-all are compact icon chips.

Full history: [CHANGELOG.md](CHANGELOG.md).

## Install / ইনস্টল
1. ফোনে `MatraKi-Keyboard-v3.5.apk` ডাউনলোড করে খুলুন। / Download and open the APK on your phone.
2. প্রয়োজনে “Install unknown apps” অনুমতি দিন। Play Protect সতর্কবার্তা দেখাতে পারে (Play Store-এর বাইরের অ্যাপ বলে) — “Install anyway” চাপুন।
   Allow “Install unknown apps” if asked. Play Protect may warn because the app is sideloaded — tap “Install anyway”.
3. অ্যাপটি খুলে **MatraKi চালু করুন** → **কিবোর্ড বেছে নিন**। / Open the app, enable MatraKi, then select it as your keyboard.

## FAQ
**Is MatraKi for Android free?** Yes. It is free and open source under GPL-3.0.

**Does it work offline?** Yes, except translate, which sends only the text you choose to translate to Google.

**Can I type with Bijoy key positions?** Yes — the Unijoy layout uses Bijoy-style key positions and types Unicode Bangla.

## বিল্ড / Build from source
Requirements: JDK 17, Android SDK 34 (build-tools 34.0.0), Gradle 8.x.

```bash
cd android
echo "sdk.dir=/path/to/Android/sdk" > local.properties
gradle :app:assembleDebug          # debug APK → app/build/outputs/apk/debug/
```

Signed release build — create a gitignored `android/keystore.properties`:

```properties
storeFile=my-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

(or set `MATRAKI_STORE_FILE`, `MATRAKI_STORE_PASSWORD`, `MATRAKI_KEY_ALIAS`, `MATRAKI_KEY_PASSWORD`), then run `gradle :app:assembleRelease`. Without these the release APK is built unsigned.

## Developer
**Md Sojib Hossain** (মোঃ সজীব হোসেন) · [Facebook](https://www.facebook.com/hossain.sojibs) · [Support MatraKi](https://www.supportkori.com/sojib) · [Main README](../README.md)
