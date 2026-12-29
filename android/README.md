# MatraKi (মাত্রা-কী) — Free Bangla Keyboard for Android (v4.0)

**MatraKi for Android** is a free, open-source **Bangla keyboard for Android** and the mobile companion to the MatraKi desktop keyboard for Windows, macOS and Linux. Type Bangla and English with an Avro-style phonetic layout, Probhat, Unijoy, Bijoy, National (Jatiya), InScript, Avro Easy or Borno, write by hand, or speak with voice typing, with glide typing, next-word prediction and spelling fixes. It installs as a **Bengali keyboard APK** — no Play Store account needed.

মাত্রা-কী অ্যান্ড্রয়েড — বাংলা ও ইংরেজি লেখার জন্য দ্রুত, স্মার্ট ও বিনামূল্যের **বাংলা কিবোর্ড**। ফনেটিক (অভ্রের মতো), প্রভাত, ইউনিজয়, বিজয়, জাতীয়, ইনস্ক্রিপ্ট, অভ্র ইজি ও বর্ণমালা লেআউটে, হাতে লিখে বা মুখে বলে **বাংলা টাইপিং** করুন — গ্লাইড টাইপিং, পরের শব্দের পূর্বাভাস ও বানান সংশোধনসহ।

[![Download APK](https://img.shields.io/badge/Download-APK%20v4.0-1A73E8?style=for-the-badge&logo=android&logoColor=white)](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/android-v4.0/MatraKi-Keyboard-v4.0.apk)
[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B%20(API%2024)-3DDC84?style=for-the-badge&logo=android&logoColor=white)](#install--ইনস্টল)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-3b82f6?style=for-the-badge)](../LICENSE)

## ⬇ Download the Bengali Keyboard APK

| Version | File | Requirement | Link |
| :--- | :--- | :--- | :--- |
| **v4.0** (latest) | `MatraKi-Keyboard-v4.0.apk` | Android 7.0+ (API 24) | [**Direct APK download**](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/android-v4.0/MatraKi-Keyboard-v4.0.apk) · [Release page](https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/tag/android-v4.0) · SHA-256 in `MatraKi-Keyboard-v4.0-SHA256SUMS.txt` |

Free · open source (GPL-3.0).

> ### ⚠ v3.24 থেকে v4.0: একবার আনইনস্টল করে ইনস্টল করুন
> v4.0 থেকে মাত্রা-কী নতুন সাইনিং কী-তে সাইন করা (সার্টিফিকেট SHA-256 `d76a7101c3fbe0dad741c4b43ae2064d605eff5f0ae2afedd32057edbdd12e00`)। পুরোনো কী আর নেই, তাই অ্যান্ড্রয়েড v3.24-এর ওপর সরাসরি আপডেট নেবে না («App not installed» / «Package conflicts»)।
> 1. পুরোনো অ্যাপে **সেটিংস › ব্যাকআপ ও রিস্টোর › «ব্যাকআপ ফাইল সেভ করুন»** — শেখা শব্দ, শর্টকাট, থিম ফাইলে থাকবে।
> 2. পুরোনো মাত্রা-কী **আনইনস্টল** করুন।
> 3. `MatraKi-Keyboard-v4.0.apk` ইনস্টল করুন, কিবোর্ড চালু করুন, তারপর **ব্যাকআপ থেকে রিস্টোর** করুন।
>
> এটা একবারই। v4.0 থেকে পরের সব আপডেট অ্যাপের ভেতরেই নামে ও ইনস্টল হয়।
>
> **From v3.24 to v4.0: uninstall once.** v4.0 is signed with a new key (the old one is lost), so Android won't install it over v3.24. Save a backup (Settings › Backup & restore), uninstall, install v4.0, restore. Updates after v4.0 install inside the app.

## লেআউট / Layouts
- **ফনেটিক (Phonetic, Avro-style)** — `ami banglay gan gai` → আমি বাংলায় গান গাই
- **প্রভাত (Probhat)**
- **ইউনিজয় (Unijoy)** — Bijoy key positions, Unicode order (g + kar = vowel)
- **বিজয় (Bijoy, classic)** — same keys, classic order: ি ে ৈ before the consonant, র্ after it
- **জাতীয় (National / Jatiya)** — Bangladesh Computer Council standard
- **ইনস্ক্রিপ্ট (InScript)** — Indian government standard
- **অভ্র ইজি (Avro Easy)**
- **বর্ণমালা (Borno)**
- **হাতে লেখা (Handwriting)** — write Bangla or English with your finger; recognized online about 0.6 s after you stop (off in incognito and password fields)
- **English (QWERTY)**

সেটিংস › লেআউট থেকে চালু করুন, স্পেস বারে লং-প্রেস করে লেআউট বদলান। / Turn layouts on in Settings › Layouts; long-press the space bar to pick one.

## বৈশিষ্ট্য / Features
- **Voice typing / ভয়েস টাইপিং:** tap the mic in the toolbar. Since v3.10 the default engine is **«স্মার্ট» (Smart)**: Bangla is heard by your phone's own speech recognizer (Google, bn-BD) right inside the keyboard with live text, and English goes to **Whisper AI (Groq)** with a built-in key (no setup; your own free Groq key is optional). **AI cleanup** (Groq) then removes fillers, applies self-corrections and adds । ? and commas, never translating. Settings › ভয়েস also offers «শুধু ফোনের ভয়েস» and «শুধু Whisper». If the in-keyboard recognizer isn't available, the phone's voice dialog opens instead. The microphone permission is used only after you tap the mic.
- **Glide typing** and swipe-up for corner numbers/symbols — গ্লাইড টাইপিং
- **Word suggestions & next-word prediction** (Bangla + English), **spelling fixes**, and it **learns your words** — শব্দ সাজেশন, পূর্বাভাস ও বানান সংশোধন
- **Emoji** in Unicode categories (Recent, Smileys … Flags) with a jump-to tab bar, search, Bangladesh phrase packs and **kaomoji** — ইমোজি ও কাওমোজি
- **Clipboard** history with pins and auto-expire — ক্লিপবোর্ড
- **One-hand mode** — এক হাতে টাইপিং
- **Translate** Bangla ⇄ English (needs internet) and **Banglish → Bangla** convert — অনুবাদ ও বাংলিশ রূপান্তর
- **Smart tools:** `=` math & unit conversion, `!` snippets, `@today` Bangla and Hijri date, `500tk` → ৫০০ টাকা, taka in words, `1la` → ১লা
- **17+ themes** (including Onyx) plus a custom/photo theme — থিম
- **Incognito mode**, **OTP chip**, **number pad** for phone/number fields
- **Backup & restore**, and a bilingual **Bangla/English settings app**
- **Offline:** everything except translate, handwriting and voice runs on the phone — অনুবাদ, হাতে লেখা ও ভয়েস ছাড়া সব অফলাইনে

## What's new in v4.0
- **Built-in updater / বিল্ট-ইন আপডেটার:** checks on app open and every ~12 h; «নতুন আপডেট» card in Settings and a notification; downloads inside the app with progress; a stopped download resumes; the file's size, SHA-256 and signing certificate are checked before Android's install screen opens (PackageInstaller). Android 8+ asks once for «Install unknown apps» for MatraKi — the app explains why in Bangla.
- **Smarter typing / আরও স্মার্ট:** Bangla Wikipedia word and next-word statistics (CC BY-SA 4.0) merged into the dictionary: 158,235 words (+8,235), 116,643 next-word pairs after 28,513 words (was 63,975 after 13,456). The on-device AI model is unchanged.
- **Clipboard / ক্লিপবোর্ড:** copies from password fields and copies the app marks sensitive (Android 13+ `EXTRA_IS_SENSITIVE`) are never kept; card numbers and generated passwords neither.
- **Suggestion bar / সাজেশন বার:** a tap commits exactly the word you saw even if the strip refreshed under your finger; long-press removes a learned word (the strip and the text update at once).
- **New look / নতুন চেহারা:** minimal light (default), dark and auto app look with a blue accent; «অটো» keyboard theme uses the new MatraKi light/dark keys; Bangla UI text in Tiro Bangla Regular (no faux bold).
- **Stability / স্থিতিশীলতা:** an error in background suggestion work no longer closes the keyboard; PIN fields count as password fields; space-before-punctuation check fixed.
- Releases are now built and signed in GitHub Actions (APK + store AAB + SHA-256), no APKs in the repo.

## What's new in v3.23
- **আরও বড় ও স্মার্ট মাত্রাকি এআই / Bigger, smarter AI model:** about 2× larger (embedding 512, GRU 1024, 9.35 M parameters, 9.6 MB int8 asset), widened from the v3.22 model and trained 60 more hours. Next-word top-3: chat 19.5→23.5 %, web 19.2→22.6 %, Wikipedia 25.3→28.0 %, English 26.0→27.8 %; completion after 2 letters: chat 42.8→45.1 %, web 44.1→44.9 %, Wikipedia 44.0→45.6 %. Still offline and private; your learned words are kept. Suggestion time about 25–32 ms vs 14–16 ms on the test machine (runs on the background suggestion thread). APK about 13.7 MB (was 9.3 MB).
- Unchanged: keyboard look, toolbar, permissions (same 6), blend weights. Not tested on a phone.

## What's new in v3.22
- **Better AI model:** 10+ more hours of training; improved next-word and word-completion suggestions for chat and web Bangla (chat next top-3 18.4→19.5%, web 18.8→19.2%). Same 5.2 MB format, same speed.

## What's new in v3.21
- **এআই রিরাইট / AI rewrite:** toolbar translate button › «রিরাইট» tab. The selection (or the text before the cursor, up to 1,500 characters) is rewritten by Groq (gpt-oss-120b, falling back to gpt-oss-20b; built-in key or your own) as «ভদ্র», «ছোট», «ফরমাল», «বন্ধুসুলভ», «বানান ঠিক» (Bangla spelling and grammar only) or «English polish». The result is shown first; «বসান» replaces the text, «কপি», «বাতিল». Busy (429), offline and key errors get a Bangla message; never runs in password fields or private mode.
- **ইমোজি সাজেশন:** about 400 Bangla and English words (খুশি 😊, ভালোবাসা ❤️, ঈদ 🌙, হাসি 😂, ধন্যবাদ 🙏, অভিনন্দন 🎉, happy, thanks …), including forms like খুশিতে, ঈদের, ভালোবাসার, smiling, and two-word phrases («শুভ সকাল»), offer an emoji at the end of the bar; a tap puts the word and the emoji. Offline map (`assets/emoji_words.txt`); Settings › টাইপিং switch (on).
- **প্রাইভেট মোড / Private mode:** turns on by itself in password fields (text, web, visible, number PIN) and fields with `IME_FLAG_NO_PERSONALIZED_LEARNING` (e.g. a browser's incognito tab), or by the switch (Settings › প্রাইভেসি ও ডেটা, or long-press space). Nothing is learned, no clipboard history, no AI / translation / Whisper / online voice / handwriting / currency-rate calls, no remembered spellings; voice only with the phone's on-device recognizer. A small lock on the logo shows it (no new toolbar icon).
- **ব্যাকআপ ও রিস্টোর:** settings and theme, shortcuts, «আমার তথ্য», voice «আমার শব্দ», learned words and word pairs, remembered spellings and AI learning in one `.matraki` file, saved and opened with the system file picker (no storage permission). The Groq key is left out unless you tick «Groq কী-ও রাখুন». The file is checked first; then «মিলিয়ে নিন» (keep this phone's settings, add the file's words and shortcuts) or «পুরোটা বদলান». Older v3.20 JSON backups still restore.
- **মুদ্রা রূপান্তর:** `=100 QAR`, `=100qar to bdt`, `=৫০ ডলার`, `=1000 টাকা in QAR`, `=$20 in qar` in the = calculator: QAR, BDT, USD, SAR, AED, KWD, OMR, MYR, SGD, EUR, GBP, INR. Rates from open.er-api.com (free, no key) at most every 6 hours, cached with their date; offline the last rates are used and «হার: ৪ ডিসেম্বর» shows in the bar; taka in lakh grouping; Bangla digits. Private mode never fetches.
- **কিবোর্ডের উচ্চতা:** 80–130 % with a live drawn preview under the slider (the open keyboard follows too); **split keyboard** on screens 600 dp or wider (tablets, landscape), switchable; keys look the same.
- **কার্সর ও এডিট:** long-press space › «কার্সর ও এডিট»: drawn arrows (hold to repeat), শুরু / শেষ, «বাছাই» (arrows select), শব্দ / সব বাছাই, কপি, কাট, পেস্ট, আনডু, রিডু, মুছুন, «কিবোর্ডে ফিরুন». The same list now has «🔒 প্রাইভেট মোড».
- **অফলাইন বাংলা ভয়েস:** no model is bundled. The phone's on-device recognizer (`createOnDeviceSpeechRecognizer`, Android 12+) is used when Google's Bangla offline pack is installed (checked with `checkRecognitionSupport` on Android 13+), with a fallback to the normal recognizer online. Settings › ভয়েস › «অফলাইন বাংলা ভয়েস»: «অফলাইনে চেষ্টা করুন», the pack's state, «বাংলা অফলাইন প্যাক নামান» (Android 13+ download request, else the phone's voice settings) and the manual steps. VoiceVocab corrections still apply.
- Unchanged: keyboard key look, toolbar (6 tools), permissions (same 6), no providers / installer, AI model. Not tested on a phone.

## What's new in v3.20
- **ট্যুরে চাপলে কাজ করে / Tour taps fixed:** on «কীভাবে ব্যবহার করবেন» the gold numbers, tabs, «ট্যুর শুরু করুন», «তালিকা দেখুন», the cards and the spotlight's «আগের» / «পরের» / «ট্যুর বন্ধ» respond again (the animated page redrew between finger-down and finger-up, and the tap was matched to the old frame). Every tappable part is also a TalkBack / Switch Access button.
- **Voice knows tech and AI names:** ChatGPT, Gemini, Claude, Copilot, Grok, DeepSeek, Perplexity, Meta AI, Midjourney, OpenAI, YouTube, Facebook, WhatsApp and more are passed to Google voice as hints (Android 13+) and to Whisper, and fixed after recognition («চ্যাট জিপিটি» → ChatGPT). Settings › ভয়েস: English spelling (default) or Bangla script, and «আমার শব্দ» for your own names and words. Ordinary words stay («ক্লাউড» becomes Claude only next to AI words).
- **নতুন ক্লিপবোর্ড / New clipboard:** clean cards in the keyboard theme, pinned items on top, small tags for links, phone numbers, codes (a tap pastes just the code) and emails, filter chips, search on the keys, swipe left to delete (with «ফেরান»), long-press to pin or delete, «সব মুছুন» asks first, auto-delete time on the clock chip (new installs: 1 hour; existing setting kept), a drawn empty state.
- **Faster:** the pressed key is drawn before the vibration call, key lookup without allocation (0.17 → 0.04 µs per touch on the JVM), the AI is warmed up when a field opens.
- **New:** «আমার তথ্য» (@name, @phone, @email, @addr; empty email and phone fields offer them), your shortcuts without «!», a word deleted by swipe comes back with «↶» in the bar, fancy letters can be turned off in Settings › টাইপিং. The «?» quick help and intro slide 5 match the current app (voice is not offline).
- Unchanged: the keyboard look, toolbar, permissions (same 6), AI model. Not tested on a phone.

## What's new in v3.19
- **«কীভাবে ব্যবহার করবেন» = keyboard tour:** a big drawn MatraKi keyboard with pulsing gold numbered hotspots and labels on the 6 toolbar buttons; tabs টুলবার / ইশারা / স্মার্ট লেখা.
- **Spotlight tour:** the screen dims around one toolbar button at a time («৪ / ৬») with a tip card, «আগের» / «পরের».
- **Gestures shown on the keyboard:** cursor drag on space, long-press space for layouts, swipe left on delete, swipe up for digits/symbols, the language key, glide (t-u-i = তুই).
- **Smart typing:** =500*15%, =1250000 in words, @today (today's real date), !salam, OTP codes, number fields — with what the suggestion bar really shows.
- **Search and «সব ফিচার»** with the match highlighted and «দেখান» jumping to the feature. Every tip checked against the current keyboard (no more wand / T / calculator toolbar icons).
- Unchanged: the keyboard, toolbar, permissions (same 6). Not tested on a phone.

## What's new in v3.18
- **নতুন «মাত্রাকি এআই» / New on-device AI model:** twice as large (4.96 M parameters, 8,000-piece tokenizer, 5.2 MB asset), trained on Bangla web text (FineWeb-2) and everyday conversation (Tatoeba) as well as Wikipedia. Still offline and private; your learned words are kept.
- **Better predictions for real typing** (top-3, `AiEvalTest`): chat-style next word 11.4 % → 18.4 %, web text 12.0 % → 18.8 %; completion after two letters chat 33.4 % → 41.8 %, web 35.0 % → 43.6 %, Wikipedia 40.6 % → 43.3 %. Wikipedia next word 25.2 % → 24.6 % and English next word 26.0 % → 25.2 % (slightly lower). Next-word request ≈ 15 ms median (JVM). Full table: [ai/MODEL.md](ai/MODEL.md).
- APK ≈ 9.2 MB. Unchanged: keyboard, app design, toolbar, permissions (same 6). Not tested on a phone.

## What's new in v3.17
- **নতুন প্রিমিয়াম, হালকা ডিজাইন / Premium light redesign:** every Settings tab, page and dialog — ivory page, white cards with a warm hairline and soft shadow, deep ink text, champagne-gold buttons, animated gold toggles, gold sliders with a value pill, gold segmented pills, a gold pill behind the selected tab, big headers, settings grouped in cards, one set of drawn line icons and chevrons, light status/navigation bars. All text ≥ 4.5 : 1. Every setting is still there.
- **নতুন পরিচিতি / New intro (design 11, light):** five slides with a frosted-glass card (gold chip, reflection, a gold disc behind it), a two-line headline with the second line in gold, a thin gold progress line and a brushed-gold button; a gold shine sweeps across, the card tilts slightly (no motion when the phone's animations are off). «চালু করুন» on slide 2 opens the keyboard settings.
- **«অ্যাপের রং কিবোর্ডের থিমে» (Settings › থিম):** off by default; on = the app takes the keyboard theme's colours.
- **Key-press animations fixed:** the effect now grows while the key is held and fades out after you lift your finger (180–250 ms), with a live preview in Settings › থিম › «অ্যানিমেশন»; the optional slide-up on open is visible too.
- **«কাতার» themes (5):** কাতারের পতাকা, দোহার রাত, মরুভূমির সূর্যাস্ত, ১৮ ডিসেম্বর · কাতার জাতীয় দিবস, মুক্তা ও সাগর — 60 themes in total.
- **Arabic layout (العربية):** standard Arabic 101, harakat and hamza on ⇧ and long-press, Arabic-Indic digits with «বাংলা সংখ্যা»; off by default.
- Unchanged: the keyboard itself, toolbar, permissions (same 6). Not tested on a phone.

## What's new in v3.16
- **ক্র্যাশ ঠিক / Crash fixed:** tapping «⋯» on the emoji row no longer closes the keyboard (the row's velocity tracker was recycled twice when the panel replaced the row mid-tap). Every panel (emoji, clipboard, edit, calculator, translate) now opens through a guard: an error is written to the crash log (Settings › About) and the keys come back.
- **«মুক্তিযুদ্ধ» themes (Liberation War 1971, no people):** মুক্তিযুদ্ধ ১৯৭১ (red sun rising over paddy, flag green `#006A4E`), শিখা চিরন্তন (the Eternal Flame on its plinth), শহীদ বুদ্ধিজীবী স্মৃতিসৌধ (Rayer Bazar's curved brick wall, abstract), ১৬ ডিসেম্বর · বিজয় (the map of Bangladesh with the red sun and fireworks).
- **«মিনিমাল» themes:** কাগজ, মনো, মনো কালো, স্লেট, পাথর, সেজ সবুজ, কুয়াশা, খাঁটি কালো (AMOLED), খাঁটি সাদা — flat colours, no artwork.
- **«ভালোবাসা» themes:** হৃদয়, গোলাপ, গোলাপি আভা, ভালোবাসার রেখা (hearts, roses, a pink glow and a one-line heart drawing; no couples or faces). Text ≥ 4.5 : 1 on every new theme (tested).
- **«অ্যানিমেশন» (Settings › থিম):** on/off plus a key-press effect — কিছু না, রিপল (default), পপ, গ্লো, স্পার্কল — drawn inside the keyboard with preallocated paints, ≤ 150 ms, switched off when the phone's animation scale is 0; optional «খোলার সময় নিচ থেকে উঠে আসবে».
- **No popup on language switch** (the layout-name toast is gone; the LANG key shows the layout). The first-open intro is all Bangla, with a drawn arrow instead of the → glyph Tiro Bangla lacks.

## What's new in v3.15
- **থিম ভাগে ভাগে / Themes in sections:** Settings › থিম — «মডার্ন», «রঙিন», «বাংলাদেশের দিবস», «উৎসব», «ইসলামিক উৎসব», «নিজের ছবি ও রং», each tile a live mini keyboard.
- **21 new themes, drawn in code (no images):** Aurora, Sunset, Ocean, Neon, Nord, Frost, Blossom · একুশে (Shaheed Minar), স্বাধীনতা দিবস (National Memorial), বিজয় দিবস (fireworks, flag green #006A4E and red #F42A41) · পহেলা বৈশাখ (alpona), বসন্ত · ফাল্গুন (marigolds), বর্ষা (kadam flowers), নবান্ন (paddy), সাকরাইন (kites) · ঈদুল ফিতর, ঈদুল আযহা, রমজান, শবে বরাত · শবে কদর, ঈদে মিলাদুন্নবী, হিজরি নববর্ষ (crescent, stars, lanterns, geometric patterns, domes). Readable text on every theme (contrast-tested).
- **নিজের ছবি / Photo theme fixed:** any picture keeps the keyboard's height; it's cropped to fit, EXIF-rotated, with top / middle / bottom position, dim and a soft (blur) option.
- **পরিচিতি / Intro:** a short swipeable slideshow on first open (Settings › «পরিচিতি আবার দেখুন»).
- **সংখ্যার সারি / Number row:** fully filled keys with bold digits.
- **ইমোজি / Emoji:** the emoji row scrolls sideways; new collections in the panel — মজার, অনুভূতি, ভালোবাসা, বাংলাদেশ, উৎসব ও ঈদ.

## What's new in v3.14
- **কী-এর মাঝের ফাঁক / Key spacing:** Settings › থিম › «কিবোর্ডের চেহারা» › «কী-এর মাঝের ফাঁক» — horizontal gap 0–10 dp and vertical gap 0–14 dp, set separately with a slider (0.2 dp steps) or − / + (0.5 dp); the default 5.6 × 8.4 dp is exactly the v3.13 look, a v3.13 spacing percentage carries over, «ফাঁক আগের মতো করুন» resets. A keyboard that is already open (e.g. the «এখানে লিখে দেখুন» box right under the sliders) updates live. The touch area of each key stays the full cell, so a wider gap never makes keys harder to hit.
- **শুধু জনপ্রিয় ইমোজি / Top emoji only:** the emoji panel is one compact grid of the 158 most-used emoji (Unicode emoji frequency ranking plus everyday Bangladesh picks 🤲 🌙 🕌 🇧🇩 ☕ 🍛), your recently and most-used emoji first, with your skin tone; the nine category tabs and the phrase/kaomoji tabs are gone, search is a button in the bottom row. Emoji the phone's font can't draw are left out.
- **Lighter keyboard:** layouts are built once per session and reused (ABC ⇄ 123 and reopening no longer rebuild every key or redraw an unchanged keyboard), the cached key bitmap is redrawn only when a look setting really changed, swipe-up alternates / glide letter centres / row lookups are cached instead of recomputed on every move or frame, no RectF per emoji-row frame, no map per Unijoy key. Emoji panel data is 158 emoji instead of ~1,850 parsed and glyph-probed at start-up. APK 6,527,111 → 6,444,898 bytes (Tiro Bangla without TrueType hinting, every glyph and OpenType lookup kept; unused Kotlin metadata and the emoji category list dropped).

## What's new in v3.13
- **মাত্রাকি এআই / MatraKi AI:** a tiny language model (GRU over 6,000 SentencePiece small tokens, 2.4 M parameters, int8, 2.6 MB) that runs inside the keyboard in pure Kotlin — offline, nothing leaves the phone. Next-word prediction blended with the dictionary, word completion re-ranking, a 2–3 word phrase chip when it is confident, better picks among voice alternatives and spelling corrections. On held-out Bangla Wikipedia sentences next-word top-3 goes from 13.3 % (dictionary bigrams) to 25.2 % ([MODEL.md](ai/MODEL.md), honest caveats there).
- **Personal learning on the phone:** the AI learns which small tokens you use after which (decays over time; never in password, email, incognito or no-suggestion fields), stored only in the app, included in your backup file. Settings › Typing & suggestions: «মাত্রাকি এআই» on/off and «এআই-এর শেখা মুছুন».
- **Faster and lighter:** dictionaries are compact binary files (generated by a committed test from the text sources in `app/src/dictsrc`) and memory-mapped — load 190 ms → 2.4 ms (Bangla) and 49 → 2.3 ms (English) on the JVM, Java heap 42 → 11 MB; rare bigram pairs pruned and stored as word ids; English loads only when needed; suggestions are computed on a background thread (stale work dropped); the idle keyboard is drawn once into a cached bitmap; haptics/sound settings cached for touch-down; label fonts subset to Bangla + Latin (Tiro Bangla kept whole); learned words saved in a debounced batch; translation and voice cleanup results cached with back-off on HTTP 429; Settings › Typing stats shows key-press-to-screen latency and AI inference time.

## What's new in v3.12
- **লাইভ ভয়েস টাইপিং / Live voice typing:** Google's recognizer runs inside the keyboard and the words appear in the text field as you speak (composing text). **Long dictation** keeps listening after each pause until ✓ or a long silence; Android 13+ prefers the offline Bangla pack when it is installed and passes your most-typed words plus common dictionary words as hints. The N-best rescoring and the Groq AI cleanup (at the end of the session) are kept; Whisper stays for English; the old voice dialog is still the fallback.
- **ভয়েস কমান্ড / Voice commands:** «দাঁড়ি» → ।, «কমা» → ,, «প্রশ্নবোধক» → ?, «বিস্ময়সূচক» → !, «নতুন লাইন», «মুছে ফেলো» (last word); English: full stop, comma, question mark, exclamation mark, new line, delete that. Sentences without an end mark get । (or ? with কি/কেন/কোথায়/কে/কখন/কীভাবে…).
- **লেখার টুলস / Text tools (toolbar translate button):** offline **Bijoy ⇄ Unicode** (SutonnyMJ table with pre-base kar and reph reordering) and **সাধু ⇄ চলিত** (≈1,000 verb forms and pronouns), plus translation, for the selection, the current line or the clipboard; one tap for today's Bangla date with বঙ্গাব্দ and ১২৩ ⇄ 123.
- **বাংলা বানান যাচাই / Bangla spell check:** after a misspelled word the suggestion bar shows corrections (Bangla Academy list, ি/ী ু/ূ ন/ণ শ/ষ/স swaps, dictionary edit distance) and «কি → কী» before নাম/খবর/ব্যাপার…
- **ভাসমান কিবোর্ড / Floating keyboard:** a smaller keyboard you drag by its handle (one-handed side panel ⧉ or Settings › Height & one-handed mode); the app stays usable around it.
- **Crash log** (Settings › About, copy button, never uploaded), **privacy page** ([privacy.html](https://sojibcreates-maker.github.io/MatraKi-Keyboard/privacy.html)), pinned clipboard items in backups, glide decoders load only when glide typing is on. Permissions unchanged; no new components.

## What's new in v3.11
- **আরও নির্ভুল ভয়েস / More accurate voice:** Bangla takes the best of Google's 5 alternatives using the dictionary and bigrams; the AI cleanup now sees the text before the cursor, your learned words and the other alternatives, fixes mis-heard words, keeps every word you said, adds । ? , and Bangla digits. English Whisper uses large-v3 with your words as a hint.
- **ইংরেজি অটো-কারেক্ট / English autocorrect:** neighbouring-key slips (wprld → world), teh → the, dont → don't, im → I'm, i → I; ⌫ right after a correction restores your word and learns it.
- **বেশি সাজেশন / More suggestions:** up to 8 (first three wide, swipe for more), completions + typo matches + next-word predictions for Bangla and English; learns your word pairs; long-press removes a learned word.
- **ইমোজি সাজানো / Organised emoji:** Recent, Smileys & Emotion, People & Body, Animals & Nature, Food & Drink, Travel & Places, Activities, Objects, Symbols, Flags with an icon tab bar; Bangla section names.
- **প্রভাত / Probhat:** checked against the standard Probhat map; a kar at the start of a word becomes its vowel; long-press for juktakkhor and extra letters; Bangla suggestions and next-word predictions.
- **দ্রুত / Faster:** dictionaries load in about half the time, cached suggestions in microseconds, smoother key drawing. Permissions unchanged.

## What's new in v3.10
- **বাংলায় Google ভয়েস + AI ক্লিনআপ, ইংরেজিতে Whisper AI / Hybrid voice:** Whisper's Bangla wasn't accurate enough, so Bangla now uses your phone's own Google voice directly inside the keyboard (live partial text, brass level meter, «শুনছি…», ✓ / ✕). AI cleanup (`openai/gpt-oss-120b` → `gpt-oss-20b` on Groq) then adds । ? and commas, drops উম/আ and applies self-corrections («কাল, মানে পরশু» → «পরশু»), fixing only obvious spelling and never translating. English keeps Whisper AI.
- **Settings › ভয়েস:** «স্মার্ট (বাংলায় Google, ইংরেজিতে Whisper)» is the new default for everyone (set once on upgrade) / «শুধু ফোনের ভয়েস» / «শুধু Whisper». The own-key card is unchanged.
- **Fallback:** if the in-keyboard recognizer isn't available or fails to start, the phone's voice dialog opens (and its text is cleaned up too). Permissions unchanged.

## What's new in v3.9
- **Built-in Whisper AI voice, no setup / বিল্ট-ইন Whisper AI ভয়েস, কোনো সেটআপ লাগবে না:** Whisper AI is now the default voice engine and works right away; no key needed.
- **Own key optional / নিজের কী (ঐচ্ছিক):** Settings › ভয়েস still has a field for your own free Groq key (console.groq.com/keys, «টেস্ট»); when set it overrides the built-in key, and «বিল্ট-ইন কী ব্যবহার করুন» switches back.
- **Automatic fallback:** on a busy limit (429, toast «Whisper ব্যস্ত, ফোনের ভয়েস চালু হলো»), a rejected key or no connection, the phone's voice opens instead.
- **Fair use of the shared key:** 60 s per recording by default (up to 2 minutes in settings), silent recordings are never uploaded, clips over 30 s use `whisper-large-v3-turbo`.
- Building from source: put a Groq key in `android/secrets/groq.key` (gitignored) to bake it in, XOR-masked; without it the build uses the phone's voice.

## What's new in v3.8
- **Whisper AI voice typing / Whisper AI ভয়েস টাইপিং:** Settings › ভয়েস › «ভয়েস ইঞ্জিন» → Whisper AI (Groq). Paste your own free Groq API key (from console.groq.com/keys; it stays on the phone and is never put in backups) and tap «টেস্ট». The mic then records inside the keyboard (pulsing mic, level meter, timer, ✓ send, ✕ cancel, auto-stop after 2 s of silence, 5 min max) and `whisper-large-v3` types accurate Bangla or English («দ্রুত মোড» uses `whisper-large-v3-turbo`).
- **AI ক্লিনআপ:** removes উম/আ/um/uh, applies self-corrections («৬টায়, না না ৭টায়» → «৭টায়») and fixes punctuation (। in Bangla) without translating or adding words (`openai/gpt-oss-120b` on Groq; the raw transcript is kept if it fails).
- **New permission: microphone (RECORD_AUDIO)**, used only in Whisper mode and only after you tap the mic. The keyboard asks once with a Bangla explanation. Phone voice (Google speech service) still works without it.
- «কিবোর্ড খুললে শুরু হবে» now lists every layout, including জাতীয়, বিজয়, ইনস্ক্রিপ্ট, অভ্র ইজি and হাতে লেখা.

## What's new in v3.7
- **New layouts / নতুন লেআউট:** জাতীয় (National/Jatiya), বিজয় (Bijoy classic), ইনস্ক্রিপ্ট (InScript) and অভ্র ইজি (Avro Easy), with shift layers and long-press extras.
- **Handwriting / হাতে লেখা:** an Onyx drawing pad with brass ink; candidates appear in the suggestion bar; space, delete, enter, Bangla/English toggle and clear.
- **Voice typing / ভয়েস টাইপিং:** mic in the toolbar (emoji, clipboard, mic, translate, one-hand, settings) with voice cleanup (setting «ভয়েস ক্লিনআপ»). No new permissions.

## What's new in v3.6.1
- **Play Protect fix / Play Protect সমস্যার সমাধান:** v3.6 was shown as «Harmful app blocked» on some phones because it could download and install APKs inside the keyboard. v3.6.1 removes that completely: no «install unknown apps» permission, no in-app APK download or installer.
- **Updates now open a download link / আপডেট এখন ডাউনলোড লিংকে:** when a new version is out you get a notification «মাত্রা-কী X এসেছে — ডাউনলোড করতে ট্যাপ করুন». Tapping it (or «ডাউনলোড করুন» on the Updates page) opens the APK in your browser, and you install it yourself.
- If v3.6 was blocked on your phone, download v3.6.1 from the link above and install it; your settings and learned words stay.

## What's new in v3.6
- **Automatic updates / অটো আপডেট:** MatraKi checks GitHub every ~12 hours (and when you open the app), downloads a new version on Wi-Fi, verifies its SHA-256 and signature, and asks for one tap on **Install**. Your settings and learned words stay.
- New **Settings › Updates / আপডেট** page: check now, auto check, auto download on Wi-Fi, notifications, and the changelog.
- One-time note: v3.5 and older don't have the updater, so install v3.6 manually once; from then on updates arrive by themselves.

## What's new in v3.5
- Enter key shows an icon matching the field's action (send, search, go, next, done, new line).
- Redesigned Shift (caps-lock state) and Delete keys.
- Clipboard pin, unpin, close and clear-all are compact icon chips.

Full history: [CHANGELOG.md](CHANGELOG.md).

## Install / ইনস্টল
1. ফোনে `MatraKi-Keyboard-v4.0.apk` ডাউনলোড করে খুলুন। / Download and open the APK on your phone.
2. প্রয়োজনে “Install unknown apps” অনুমতি দিন। Play Protect সতর্কবার্তা দেখাতে পারে (Play Store-এর বাইরের অ্যাপ বলে) — “Install anyway” চাপুন।
   Allow “Install unknown apps” if asked. Play Protect may warn because the app is sideloaded — tap “Install anyway”.
3. অ্যাপটি খুলে **MatraKi চালু করুন** → **কিবোর্ড বেছে নিন**। / Open the app, enable MatraKi, then select it as your keyboard.

## Automatic updates / অটো আপডেট
Since v4.0 the app («github» build) updates itself. It reads the feed [`android/update.json`](update.json) from
`https://raw.githubusercontent.com/sojibcreates-maker/MatraKi-Keyboard/main/android/update.json`
(fallback: jsDelivr) when the settings app opens (at most every 30 min), every ~12 h (JobScheduler) and on *Settings › Updates › Check for updates*:

```json
{ "versionCode": 38, "versionName": "4.0",
  "apkUrl": "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/tag/android-v4.0",
  "apkDirect": "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/android-v4.0/MatraKi-Keyboard-v4.0.apk",
  "certSha256": "d76a7101c3fbe0dad741c4b43ae2064d605eff5f0ae2afedd32057edbdd12e00", "resignedAfter": 37,
  "minSdk": 24, "date": "…", "notes_bn": "…", "notes_en": "…", "sha256": "<sha256 of the APK>", "size": 0 }
```

- v4.0+: «নতুন আপডেট» card + notification → «ডাউনলোড» (in the app, progress, resume) → size + SHA-256 + package name +
  higher versionCode + signing certificate (`certSha256` = the certificate compiled into the app) → «ইনস্টল» (PackageInstaller
  session; Android shows its confirmation). Android 8+ needs «Install unknown apps» for MatraKi once; the app explains it.
  Downloads only from github.com / *.githubusercontent.com. The «store» build (AAB) has no updater and no install permission.
- v3.24 and older open `apkUrl` in the browser: it is the release page, and the first note lines tell them to back up,
  uninstall and install once (`resignedAfter: 37` = builds up to versionCode 37 used the old key).

## Publishing an update / নতুন আপডেট প্রকাশ
1. Bump `versionCode` and `versionName` in `android/app/build.gradle.kts`; add `android/notes/v<versionName>.json`
   (`notes_bn`, `notes_en`, one change per line) and the `android/CHANGELOG.md` entry. Commit to `main`.
2. Create the GitHub release `android-v<versionName>` (or run the *Android release* workflow by hand with that tag).
3. `.github/workflows/android-release.yml` runs the unit tests and lint, builds the signed «github» APK and «store» AAB with the
   key from the repo secrets (`MATRAKI_KEYSTORE_B64`, `MATRAKI_STORE_PASSWORD`, `MATRAKI_KEY_ALIAS`, `MATRAKI_KEY_PASSWORD`),
   checks the certificate, uploads the APK, AAB and `SHA256SUMS.txt` to the release, and only then rewrites `android/update.json`.
   Optional secret `GROQ_API_KEY` = the built-in Whisper voice key.
4. APKs are no longer committed to `android/release/` (the old files stay for old links).

Never sign with another key: installed apps refuse an update whose certificate differs from `certSha256`.

## FAQ
**Is MatraKi for Android free?** Yes. It is free and open source under GPL-3.0.

**Does it work offline?** Yes, except translate, which sends only the text you choose to translate to Google, handwriting, and voice. See the [privacy page](https://sojibcreates-maker.github.io/MatraKi-Keyboard/privacy.html).

**Can I type with Bijoy?** Yes — v3.7 adds a Bijoy layout with the classic typing order, and Unijoy keeps the same keys in Unicode order.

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
