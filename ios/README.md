# মাত্রা-কী কীবোর্ড — iOS (iPhone)

The iOS port of MatraKi Keyboard (Android v4.3 is the reference). A container app (SwiftUI) plus a custom keyboard
extension (UIKit), both built on a shared Swift package with the typing engine.

- **Free distribution, no Apple Developer account.** CI builds an **unsigned `.ipa`**; you sideload it with a free
  Apple ID (AltStore or Sideloadly). There is no App Store / TestFlight build.
- Bundle ids: app `com.sojib.matraki`, keyboard `com.sojib.matraki.keyboard`, App Group `group.com.sojib.matraki`.
- iOS 16 or newer, iPhone.

## ইনস্টল করার নিয়ম (বিনা খরচে, সাইডলোড)

মাত্রা-কী iOS অ্যাপ স্টোরে নেই। GitHub রিলিজ থেকে `MatraKi-ios-…-unsigned.ipa` নামিয়ে নিজের ফ্রি Apple ID দিয়ে iPhone-এ বসাতে হয়।
টাকা লাগে না, তবে ফ্রি Apple ID-তে সাইন করা অ্যাপ **৭ দিন** পর বন্ধ হয়ে যায় — তখন আবার রি-সাইন (refresh) করতে হয়।

### উপায় ১: AltStore (Windows বা Mac লাগবে)
1. কম্পিউটারে **AltServer** বসান: https://altstore.io (Windows-এ iTunes ও iCloud-এর Apple ওয়েবসাইটের সংস্করণ লাগে)।
2. iPhone USB দিয়ে লাগান, AltServer মেনু › *Install AltStore* › আপনার iPhone › Apple ID ও পাসওয়ার্ড দিন।
3. iPhone-এ: সেটিংস › জেনারেল › VPN ও ডিভাইস ম্যানেজমেন্ট › আপনার Apple ID › *Trust*। iOS 16+ হলে সেটিংস › প্রাইভেসি ও সিকিউরিটি › **Developer Mode** চালু করে রিস্টার্ট দিন।
4. `.ipa` ফাইলটা iPhone-এ নিন (Files অ্যাপে)। AltStore › My Apps › **+** › `.ipa` বেছে নিন।
5. **প্রতি ৭ দিনে** AltStore › My Apps › *Refresh All* (কম্পিউটার আর iPhone একই Wi-Fi-তে, AltServer চালু থাকলে নিজেও রিফ্রেশ হয়)।

### উপায় ২: Sideloadly (Windows বা Mac)
1. https://sideloadly.io থেকে Sideloadly নামিয়ে খুলুন, iPhone USB দিয়ে লাগান।
2. `.ipa` টেনে Sideloadly-তে ফেলুন, Apple ID দিন, *Start*।
3. iPhone-এ প্রোফাইল Trust আর Developer Mode — উপরের ৩ নম্বর ধাপের মতো।
4. ৭ দিন পর আবার একই `.ipa` দিয়ে *Start* (সেটিংস ও শেখা শব্দ থেকে যায়)।
   Sideloadly-র *Advanced options*-এ App Group / extension বাদ দেবেন না — কীবোর্ডটা অ্যাপের ভেতরের extension।

### কীবোর্ড চালু করুন
1. সেটিংস › জেনারেল › কিবোর্ড › কিবোর্ডস › **নতুন কিবোর্ড যোগ করুন** › **মাত্রা-কী**।
2. মাত্রা-কী-তে ট্যাপ করে **Allow Full Access** চালু করুন। এটা লাগে ক্লিপবোর্ড ইতিহাস, ভয়েস টাইপিংয়ের লেখা ফেরত আনা,
   কম্পন/কী-র শব্দ আর অ্যাপের সাথে শেখা শব্দ ও সেটিংস ভাগ করতে। মাত্রা-কী কোনো লেখা ইন্টারনেটে পাঠায় না।
3. যেকোনো লেখার ঘরে 🌐 চেপে ধরে মাত্রা-কী বেছে নিন।

> সাইডলোড টুল (AltStore/Sideloadly) App Group-এর নাম বদলে দিলেও (যেমন `group.com.sojib.matraki.<TEAMID>`) অ্যাপ আর
> কীবোর্ড নিজের provisioning profile থেকে আসল নামটা পড়ে নেয়, তাই সেটিংস ও শেখা শব্দ ভাগ হয়। তবু না মিললে অ্যাপটা মুছে
> নতুন করে বসান, আর টুলে App Group / entitlements রাখার অপশন চালু রাখুন।

## Android-এর সাথে তুলনা (বাংলা প্যারিটি টেবিল)

| ফিচার | iOS | মন্তব্য |
|---|---|---|
| ফনেটিক (অভ্র-ধাঁচ) | ✅ আছে | Android-এর Phonetic.kt-এর হুবহু পোর্ট; ৩০৩০ শব্দে Android-এর ফলের সাথে মিলিয়ে টেস্ট |
| প্রভাত, জাতীয়, বিজয় (ক্লাসিক ক্রম), ইউনিজয়, বর্ণমালা, ইনস্ক্রিপ্ট, অভ্র ইজি, ইংরেজি | ✅ আছে | একই কী-ম্যাপ ও টাইপিং নিয়ম (কার → স্বরবর্ণ, বিজয়ে ি/ে আগে, র্ পরে) |
| অভিধান, সাজেশন, পরের শব্দ, টাইপো ঠিক, ইংরেজি অটো-কারেক্ট ও কন্ট্রাকশন | ✅ আছে | Android-এর একই `bn_index.bin`/`bn_bigrams.bin`/`en_*.bin`; ৬১০ শব্দে Android-এর সাথে হুবহু মিল |
| শেখা শব্দ, শব্দজোড়া, সময়ের সাথে কমে যাওয়া, ফনেটিক মেমরি | ✅ আছে | Android-এর ফাইল ফরম্যাট (user_bn.txt …), তাই ব্যাকআপ দুদিকে চলে |
| বিজয় ⇄ ইউনিকোড রূপান্তর | ✅ আছে | ৪০০০ শব্দে Android-এর সাথে মিল |
| থিম: ৭৭টি (মডার্ন, ক্লাসিক, শীত, মিনিমাল, রঙিন, ভালোবাসা, দিবস, মুক্তিযুদ্ধ, কাতার, উৎসব, ইসলামিক) + হালকা/গাঢ় অটো | ✅ আছে | রং হুবহু; ছবির আর্ট সরল নকশায় (৩৪টা দৃশ্যের বদলে ১২ ধরনের মোটিফ) |
| নিজের রং, নিজের ছবি থেকে থিম, .matrakitheme ফাইল | ✅ আছে | Android-এর একই থিম-ফাইল ফরম্যাট |
| ১৭টা কী-শেপ, কী-প্রেস ইফেক্ট | ✅ আছে | ইফেক্ট: রিপল, পপ, গ্লো পুরো; বাকিগুলো সরল সংস্করণ |
| টুলবার (৬টা টুল, সাজানো যায়), সব টুল | ✅ আছে | এক হাতে / ভাসমান / হাতে লেখা / এআই রিরাইট / অনুবাদ বাদ |
| ক্লিপবোর্ড ইতিহাস (পিন, কয়েকটা একসাথে, OTP লুকানো ও নিজে মোছা, পাসওয়ার্ড/কার্ড কখনো না) | ⚠️ iOS-সীমা | Full Access লাগে; iOS কীবোর্ড পটভূমিতে ক্লিপবোর্ড দেখতে পারে না — কীবোর্ড খুললে তখন নতুন কপি জমা হয় |
| «আমার তথ্য» চিপ (AES-256-GCM, Keychain-এর কী) | ✅ আছে | পাসওয়ার্ড/প্রাইভেট ঘরে কখনো না |
| স্মার্ট চিপ: `12*5=`, ইমেইল ডোমেইন, `=১০০ km`, `!salam`, `@today`, `:smile`, কপি করা OTP | ✅ আছে | কারেন্সি রেট বাদ (নেট লাগে) |
| আনডু / রিডু, খুঁজে বদলান | ✅ আছে | iOS কীবোর্ড পুরো লেখা দেখতে পায় না, শুধু কার্সরের আশেপাশের অংশ — বড় লেখায় খুঁজে বদলান সীমিত |
| গোপন বার্তা (AES-256-GCM + PBKDF2) | ✅ আছে | Android-এর সাথে একই «🔒MK1.» ফরম্যাট — এক ফোনে লক, অন্য ফোনে খোলে (টেস্টে যাচাই) |
| ইমোজি প্যানেল, সংখ্যা ও চিহ্নের পাতা | ✅ আছে | |
| QR কোড | ✅ অ্যাপে | কীবোর্ডের QR টুল অ্যাপ খোলে |
| ভয়েস টাইপিং | ⚠️ iOS-সীমা | iOS কীবোর্ডে মাইক চালাতে দেয় না। 🎤 অ্যাপ খোলে → বলুন → «কীবোর্ডে পাঠান» → আগের অ্যাপে ফিরলে লেখা বসে যায় (App Group)। Apple-এর বাংলা না থাকলে নিজের Groq কী দিয়ে Whisper, অথবা iOS কীবোর্ডের ডিক্টেশন |
| অফলাইন বাংলা ভয়েস (1.2) | ✅ আছে | [tinyasr](https://github.com/dkaraush/tinyasr) (Apache-2.0) অ্যাপের ভেতরে চলে, কীবোর্ডে নয়। ইঞ্জিন «অটো» (মডেল থাকলে অফলাইন, নইলে অনলাইন) / «অফলাইন» / «অনলাইন»। বাংলা মডেল (≈৩৬ MB) একবার নামাতে হয়, আকার + SHA-256 মিলিয়ে রাখা হয়, «মডেল মুছুন» দিয়ে মোছা যায়। মডেল: YODAS v3 (CC BY 3.0), Silero VAD (MIT)। বিস্তারিত: `third_party/tinyasr/MATRAKI.md` |
| বাংলা ভয়েস গাইড (ইন্ট্রো) | ✅ আছে | একই রেকর্ডিং (.ogg → .m4a); সাইলেন্ট সুইচে চুপ |
| ব্যাকআপ ও রিস্টোর (.matraki) | ✅ আছে | Android-এর একই ফরম্যাট v2; ক্লিপবোর্ড/কোড/কী কখনো নয় |
| সেটিংস, ইন্ট্রো, Tiro Bangla, হালকা ডিফল্ট + গাঢ় | ✅ আছে | |
| অ্যাপের ভেতরে আপডেট (APK-র মতো) | ❌ iOS-এ নেই | নতুন `.ipa` নামিয়ে আবার সাইডলোড করুন |
| পাসওয়ার্ড ঘর, ফোন-প্যাড | ❌ iOS-এ নেই | iOS সেখানে সবসময় নিজের কীবোর্ড দেখায় |
| এক হাতে / ভাসমান কীবোর্ড, কীবোর্ডের উচ্চতা অনেক বেশি | ❌ iOS-এ নেই | iOS কীবোর্ডের ফ্রেম ঠিক করে (উচ্চতা ৮০–১৩০% চলে) |
| অন-ডিভাইস এআই মডেল (মাত্রাকি এআই), গ্লাইড টাইপিং, হাতে লেখা, অনুবাদ, আরবি লেআউট | ❌ এখনো নেই | পরের সংস্করণে বিবেচনা |

## Code layout

```
ios/
  project.yml                 XcodeGen spec (MatraKi app + MatraKiKeyboard extension)
  Packages/MatraKiCore/       Swift package: Phonetic, Layouts, Compose (fixed layouts), Dictionary (reads the
                              Android .bin assets, memory-mapped), Suggest/Qwerty/EnAuto, Typer (typing engine),
                              Bijoy, SmartTools/Smart42, MyInfo, SecretBox/AesGcm, Tools (toolbar, undo, find &
                              replace, clipboard rules), Themes (77), Backup, Settings, Emoji
    Tests/                    swift test (Linux and macOS); Gold/*.tsv were written by the Android Kotlin code
  Shared/                     Compiled into app and keyboard: App Group store, Keychain, keyboard UI
                              (KeysView, CandidateBar, panels, KeyPainter, KeyboardController)
  Keyboard/                   UIInputViewController (the extension)
  App/                        SwiftUI container app: intro + voice guide, home, themes, settings, my details,
                              voice typing, QR, backup, iOS limits; KeyboardPreview (keyboard inside the app)
  ci/shots.sh                 simulator screenshots
```

The dictionaries, emoji lists and the Tiro Bangla font are read straight from `android/app/src/main/assets`
(no copies). Voice-guide clips are `App/Resources/voice/*.m4a` (AAC 64 kb/s mono, from the Android `.ogg` files).

Build: `cd ios && xcodegen generate && open MatraKi.xcodeproj`. Engine tests: `swift test --package-path ios/Packages/MatraKiCore`.
CI: `.github/workflows/ios-build.yml` (tests, simulator build, screenshots, unsigned `.ipa` artifact).

Memory: the keyboard memory-maps the dictionaries (≈ 8 MB of files) and draws all keys in one view; it stays well
under the ~60 MB limit iOS gives keyboard extensions (not yet measured on a device).
