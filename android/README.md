# MatraKi মাত্রা-কী — Android Keyboard (v3.1)

বাংলা ও ইংরেজি লেখার জন্য দ্রুত, স্মার্ট অ্যান্ড্রয়েড কিবোর্ড — MatraKi ডেস্কটপ কিবোর্ডের অ্যান্ড্রয়েড সংস্করণ।
A fast, smart Bangla + English keyboard for Android — the mobile companion to the MatraKi desktop keyboard.

**⬇ Download APK:** [MatraKi-Keyboard-v3.1.apk](release/MatraKi-Keyboard-v3.1.apk) · Android 7.0+ (API 24) · GPL-3.0

## লেআউট / Layouts
- **ফনেটিক (Phonetic)** — `ami banglay gan gai` → আমি বাংলায় গান গাই
- **প্রভাত (Probhat)**
- **ইউনিজয় (Unijoy)** — Bijoy-style key positions, Unicode output
- **বর্ণমালা (Borno)**
- **English (QWERTY)**

স্পেস বারে লং-প্রেস করে লেআউট বদলান। / Long-press the space bar to switch layouts.

## বৈশিষ্ট্য / Features
- শব্দ সাজেশন ও পরের শব্দের পূর্বাভাস (বাংলা + ইংরেজি) — word suggestions & next-word prediction
- গ্লাইড টাইপিং ও সোয়াইপ-আপে সংখ্যা/চিহ্ন — glide typing, swipe-up for corner symbols
- অনুবাদ (বাংলা ⇄ English, ইন্টারনেট লাগে) ও Banglish → বাংলা রূপান্তর — translate & Banglish converter
- ইমোজি সার্চ, ক্লিপবোর্ড হিস্টোরি (পিন, অটো-মুছে ফেলা), শর্টকাট/স্নিপেট — emoji search, clipboard history, snippets
- এডিট প্যানেল, ক্যালকুলেটর, ফোন/নম্বর প্যাড — edit panel, calculator, number pad
- থিম (Onyx সহ), ফন্ট, ইনকগনিটো মোড — themes, fonts, incognito mode
- অফলাইন: অনুবাদ ছাড়া সব কিছু ফোনেই চলে — everything except translate works offline

## ইনস্টল / Install the APK
1. ফোনে `MatraKi-Keyboard-v3.1.apk` ডাউনলোড করে খুলুন। / Download and open the APK on your phone.
2. প্রয়োজনে “Install unknown apps” অনুমতি দিন। Play Protect সতর্কবার্তা দেখাতে পারে (Play Store-এর বাইরের অ্যাপ বলে) — “Install anyway” চাপুন।
   Allow “Install unknown apps” if asked. Play Protect may warn because the app is sideloaded — tap “Install anyway”.
3. অ্যাপটি খুলে **MatraKi চালু করুন** → **কিবোর্ড বেছে নিন**। / Open the app, enable MatraKi, then select it as your keyboard.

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

See [CHANGELOG.md](CHANGELOG.md) for what's new in v3.1.
