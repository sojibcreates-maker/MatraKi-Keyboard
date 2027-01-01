# Change Log

## [1.7.0] - 2027-01-01 — Offline Bangla voice typing / ইন্টারনেট ছাড়াই বাংলা ভয়েস টাইপিং

### বাংলা
* **অফলাইন ভয়েস টাইপিং** — বাংলা কথা এখন এই কম্পিউটারেই লেখায় রূপ নেয়, ইন্টারনেট লাগে না, অডিও কোথাও যায় না। ইঞ্জিন [tinyasr](https://github.com/dkaraush/tinyasr) (Apache-2.0)। Windows, Linux (Deepin সহ) আর macOS — তিনটিতেই।
* সেটিংস › ভয়েস টাইপিং › **ইঞ্জিন**: «অটো» (ডিফল্ট — বাংলা অফলাইন মডেল নামানো থাকলে অফলাইন, না থাকলে অনলাইন), «অফলাইন (tinyasr)», «অনলাইন (Google)»।
* **মডেল অ্যাপের সাথে আসে না** — একবার নামাতে হয় (~৩৬ MB): সেটিংসের «মডেল নামান» বোতাম থেকে, অথবা «অফলাইন» বেছে প্রথমবার মাইক চাপলে। নামানোর অগ্রগতি দেখায়, আকার আর SHA-256 মিলিয়ে তবেই রাখে। «মডেল মুছুন» দিয়ে যেকোনো সময় মুছে ফেলা যায়।
* বলার সময় ভাসমান পিলে লেখাটা সাথে সাথে দেখা যায়; বাক্য শেষ হলে কার্সরে লেখা হয়ে যায়। দাঁড়ি, কমা, প্রশ্নবোধক নিজে থেকেই বসে; «দাঁড়ি», «কমা», «নতুন লাইন», «মুছে ফেলো» — মুখের নির্দেশও আগের মতো কাজ করে। ভয়েস নোটপ্যাডেও অফলাইন চলে।
* অফলাইনে আপাতত শুধু বাংলা; ইংরেজি ভয়েস টাইপিং অনলাইনে (Google)। অফলাইন ইঞ্জিনে Google-এ অডিও পাঠানোর অনুমতি চাওয়া হয় না।
* ছোট পরীক্ষা (FLEURS-এর ৩টি বাংলা বাক্য, Windows/Linux/macOS CI): শব্দ-ভুলের হার ৮.৫%, অক্ষর-ভুল ১.১%।

### English
* **Offline voice typing** with [tinyasr](https://github.com/dkaraush/tinyasr) (vendored at commit 388ffb2, linked statically; Apache-2.0). Bangla model `bn.tzf` + Silero VAD from HuggingFace `TelegramMessenger/TinyASR` revision 0b8ad96 — not bundled: downloaded on first offline use or from Settings (35.8 MB + 1.9 MB gzip = 36 MiB, size and SHA-256 checked, unpacked to 40.3 MB / 38 MiB in the app data folder), deletable from Settings.
* Settings › Voice typing › Engine: Auto (default; offline when the Bangla model is present and the language is Bangla), Offline (tinyasr), Online (Google).
* Audio (16 kHz mono) streams to tinyasr on its own thread; the open sentence shows live on the voice pill / notepad status, finished sentences are typed at the cursor. tinyasr punctuates; spoken commands still work (the engine's own mark is dropped before a spoken one).
* About and Settings credit tinyasr (Apache-2.0), YODAS v3 (CC BY 3.0) and Silero VAD (MIT).
* `matraki-gui --voice-selftest <16 kHz wav> <out.txt>` runs the real pipeline on a recording (used in CI); `offline-asr-test` (MATRAKI_BUILD_TESTS) downloads the model with the app's downloader and reports WER on FLEURS clips.
* Build: tinyasr needs Rust 1.85+ (edition 2024). On Windows riti is linked through the same static library (`src/engine/matraki-asr`, feature `riti`) to avoid duplicate Rust std symbols.

## [1.6.4] - 2026-12-31 — New shapla icon and a launch animation / নতুন শাপলা আইকন আর শুরুতে লোগো এনিমেশন

### বাংলা
* **নতুন শাপলা আইকন** — সবুজের ওপর শাপলা ফুল, মাঝে লাল বৃত্তে সাদা «ম»। অ্যাপ, টাস্কবার, ট্রে, ইনস্টলার, স্টার্ট মেনু আর অ্যাপের ভেতরের লোগো (টপবার, «সম্পর্কে», ডায়ালগের মাথায়) — সব জায়গায় একই আইকন।
* **শুরুতে লোগো এনিমেশন** — অ্যাপ খুললে একবার: পাপড়ি ফোটে, লাল বৃত্ত আসে, সোনালি রিং আঁকা হয়, «ম» লেখা হয়, ঝিলিক দেয়, তারপর «মাত্রা-কী» নাম। প্রায় ৪ সেকেন্ড, ক্লিক করলে বা যেকোনো কী চাপলে সাথে সাথে বন্ধ। টাইপিং ইঞ্জিন আর টপবার পেছনে আগেই চালু হয়ে যায় — এনিমেশন কিছু আটকায় না।
* উইন্ডোজ লগইনের সময় নিজে চালু হলে (অটোস্টার্ট) বা কোনো কমান্ড দিয়ে খুললে এনিমেশন দেখায় না। সিস্টেমে «এনিমেশন কমাও» চালু থাকলে শুধু ০.৮ সেকেন্ড লোগো দেখায়।

### English
* **New shapla app icon** everywhere, including the in-app brand mark (top bar, About, dialog headers) which is now the icon PNG instead of the old code-drawn green square.
* **Launch splash**: the logo animation plays once when the app starts (about 4 s; click or any key skips; ends with a short fade). The top bar and typing engine start first, the splash only paints on top. Not shown for `--autostart` (login) or command-line actions; reduced motion (Windows "Show animations" off, macOS Reduce motion, `MATRAKI_REDUCED_MOTION=1`) shows the finished logo for 0.8 s. Turn it off with `MATRAKI_NO_SPLASH=1` or `ui/splash=off`. Painted live from one sprite atlas (`src/frontend/splash/`), same layers and timings as the logo video.

## [1.6.3] - 2026-12-30 — Linux and macOS on par with Windows / Linux ও macOS এখন Windows-এর সমান

### বাংলা
* **Linux (Deepin 23, Ubuntu 22.04+, Debian 12+, Linux Mint 21+, Fedora 39+)**: নতুন `.deb`, `.rpm` আর AppImage। টাইপিং ইঞ্জিন নতুন করে লেখা — fcitx5 অ্যাড-অন এখন Windows ও macOS-এর একই কোর ব্যবহার করে (ফোনেটিক, প্রভাত, জাতীয়, মুনীর অপটিমা, বর্ণ, অভ্র ইজি, বিজয়, ইউনিজয়, ইনস্ক্রিপ্ট; স্মার্ট সাজেশন, «আমার শব্দ», স্নিপেট `!`, তারিখ `@`, ইমোজি `:`, হিসাব `=`)। IBus ইঞ্জিনও প্যাকেজে আছে।
* **Linux-এ টপবার, অন-স্ক্রিন কীবোর্ড, থিম, সেটিংস, ভয়েস টাইপিং, ব্যাকআপ, শব্দ ব্যবস্থাপক, লেআউট এডিটর** — সব Windows-এর মতো। টপবারের «বাংলা / English» বোতাম fcitx5 / IBus-এ মাত্রা-কী চালু-বন্ধ করে এবং আসল অবস্থা দেখায়; অন-স্ক্রিন কীবোর্ডের চাপ আসল কী হয়ে fcitx5-এ যায়, তাই বেছে নেওয়া লেআউটে বাংলা লেখা হয়। শর্টকাট (Ctrl+Shift+Space ভয়েস, Ctrl+Alt+O কীবোর্ড …) X11-এ সারা সিস্টেমে কাজ করে।
* **Wayland**: অ্যাপ XWayland-এ চলে (টপবারের জায়গা ও «সবার উপরে» ঠিক থাকে)। সারা-সিস্টেম শর্টকাট Wayland দেয় না — ডেস্কটপের কীবোর্ড সেটিংসে নিজের শর্টকাট দিন: `matraki-gui --voice`, `--osk`, `--toggle`, `--settings`। অন-স্ক্রিন কীবোর্ডের চাপ Wayland অ্যাপে পাঠাতে `wtype` বা `ydotool` লাগে।
* **macOS**: টপবার এখন সব Space-এ ভাসমান, ক্লিক করলে ফোকাস নেয় না; «বাংলা / English» বোতাম macOS Input Source বদলায়; অন-স্ক্রিন কীবোর্ড আসল কী পাঠায় (Accessibility অনুমতি লাগে); শর্টকাট সারা সিস্টেমে; লগইনে চালু। ইনপুট মেথড এখন অ্যাপে বেছে নেওয়া লেআউট মানে (আগে সবসময় ফোনেটিক)। dmg-এ ইনস্টলার আর বাংলা-ইংরেজি ইনস্টল নির্দেশিকা; ad-hoc সই (প্রথমবার ডান-ক্লিক › Open)।
* নতুন: `matraki-gui --voice | --osk | --toggle | --bangla | --english | --settings | --clipboard | --symbols | --quit` — চলমান মাত্রা-কী-কে নির্দেশ পাঠায়।
* আপডেট ফিড: macOS আর Linux এন্ট্রি এখন 1.6.3 (আগে 1.4.0 / 1.2.0)।

### English
* **Linux**: new `.deb` (amd64), `.rpm` (x86_64) and AppImage (x86_64), built on Ubuntu 22.04 (glibc 2.35, Qt 5.15). The fcitx5 add-on was rebuilt on the same typing core as Windows and macOS (the old add-on no longer compiled against the current riti); the IBus engine ships too. Tested headless through fcitx5's test frontend on Ubuntu 22.04 and on Debian 12 (Deepin 23's base).
* **Top bar, on-screen keyboard (10 layouts, 17 themes), Settings pages, voice typing, backup, word manager, layout editor** on Linux. The bar's বাংলা / English button switches the MatraKi input method in fcitx5 (D-Bus) or IBus and follows its real state. OSK keys are sent as real key presses (XTest on X11; `wtype`/`ydotool` on Wayland), so the engine types them with the chosen layout; voice and AltGr text are pasted. Global shortcuts use X11 key grabs.
* **Wayland**: the app runs on XWayland (window placement, always-on-top). No global shortcuts for apps on Wayland — bind `matraki-gui --voice`, `--osk`, `--toggle`, `--settings` in the desktop's keyboard settings.
* **macOS**: floating non-activating top bar on every Space, Input Source switching from the bar, OSK key sending via CGEvent (needs Accessibility), Carbon global shortcuts, start at login (LaunchAgent), the input method follows the layout picked in the app, dmg with installer script and a Bangla/English install guide, ad-hoc signed (Apple silicon).
* `matraki-gui --help` lists the new command-line actions.
* Feed: macOS and Linux entries now point at 1.6.3; desktop workflows and the feed sync only react to plain `vX.Y.Z` tags (android-, ios-, lite- releases no longer touch the desktop feed).
* Windows: unchanged apart from the version number (and the voice-shortcut label shows only when the shortcut is registered).

**Downloads:** Windows `MatraKi-Keyboard-1.6.3-windows-setup.exe` · macOS `MatraKi-Keyboard-1.6.3-macos.dmg` · Linux `matraki-keyboard_1.6.3_amd64.deb`, `matraki-keyboard-1.6.3-1.x86_64.rpm`, `MatraKi-Keyboard-1.6.3-x86_64.AppImage` (`--install-engine` puts the fcitx5 engine in place).

## [1.6.2] - 2026-12-30 — Your own top bar: 5 sizes, buttons & order, modes & docking, 20 themes / নিজের মতো টপবার: ৫টি আকার, বোতাম ও ক্রম, মোড ও কিনারায় আটকানো, ২০টি থিম

### বাংলা
* **টপবারের ৫টি আকার** — ছোট থেকে বড়: «পিঁপড়ে» (২২ px), «চড়ুই» (২৬ px, আগের মতো — ডিফল্ট), «বিড়াল» (৩২ px), «হরিণ» (৪০ px), «হাতি» (৪৮ px)। আইকন আর বাংলা লেখা সাথে সাথে বড়-ছোট হয়; প্রতিটি মনিটরের স্কেলিং (১০০ %, ১৫০ % …) অনুযায়ী আলাদা করে মনে রাখে।
* **বোতাম নিজের মতো**: কোন বোতাম «সবসময়» দেখা যাবে, কোনটা «হোভারে» খুলবে, কোনটা লুকানো থাকবে — আর সারি টেনে ক্রম বদলান; এক ক্লিকে ডিফল্ট ক্রমে ফেরা যায়। চাইলে আইকনের পাশে লেখা (মাইক, বিরতি, ক্লিপবোর্ড …), লেআউটের নাম দেখানো বা শুধু আইকন, আর বাংলা/English চিহ্ন: পিল «বাংলা», ছোট «বাং / EN», অক্ষর «অ / A» বা শুধু রঙের ফোঁটা।
* **মোড ও অবস্থান**: কমপ্যাক্ট (হোভারে খোলে), সবসময় পুরো খোলা, বা অটো-হাইড (মাউস সরালে কাছের কিনারায় সরে যায়, সরু দাগটুকু থাকে); ভাসমান, অথবা স্ক্রিনের উপরে / নিচে / বাঁ / ডান কিনারায় আটকানো (বাঁ-ডানে খাড়া টপবার)। অবস্থান লক, সবসময় সবার উপরে, খোলার আগে ও বন্ধের আগে কতক্ষণ অপেক্ষা — সব বদলানো যায়। স্বচ্ছতা, কোণের গোলভাব ও বোতামের মাঝের ফাঁকও।
* **২০টি থিম**: ক্লাসিক (অ্যাপের মতো), «অন-স্ক্রিন কীবোর্ডের মতো», অটো (হালকা/গাঢ়) আর অন-স্ক্রিন কীবোর্ডের ১৭টি থিম — পরিষ্কার সাদা, কাগজ, পুদিনা, আকাশ, ল্যাভেন্ডার, অনিক্স, অ্যামোলেড, মধ্যরাতের নীল, গ্রাফাইট, গোধূলি, নিয়ন, টাইপরাইটার, ক্যান্ডি, গোলাপ বাগান, সমুদ্র, সবুজ বন, তারার রাত; সাথে নিজের মূল রং।
* **সেটিংস › টপবার**: নতুন পাতা, উপরে লাইভ প্রিভিউ (এমনিতে ও মাউস আনলে) — বদলালে আসল টপবারও সাথে সাথে বদলায়; বাতিল করলে আগেরটা ফিরে আসে। সেটিংস › আরও সুবিধা › «টপবার» থেকে খোলে।
* **টপবারে ডান-ক্লিক**: আকার (ছোট ছবি সহ), থিম, মোড ও অবস্থান, লেখা, লক, সবসময় উপরে — এক জায়গায়।
* **ঠিক করা হয়েছে**: সেটিংস › আরও সুবিধা-তে লেখা আর ডানের বোতাম/সুইচ এক সারিতে ছিল না (নিচে সরে যেত) — এখন প্রতিটি সারি আলাদা, সব সমান। গাঢ় থিমে ড্রপডাউন ও সংখ্যার ঘরে হালকা পটভূমিতে হালকা লেখা — এখন থিমের রঙে।
* টপবার এখন একটিমাত্র আঁকা অংশ: পটভূমি ও আইকন একবার এঁকে রাখা হয়, তাই খোলা-বন্ধ মসৃণ ও হালকা।

### English
* **Five top bar sizes** — «পিঁপড়ে» Ant 22 px, «চড়ুই» Sparrow 26 px (the 1.6.0 size, default), «বিড়াল» Cat 32 px, «হরিণ» Deer 40 px, «হাতি» Elephant 48 px. Icons and Bangla text scale with the bar; the size is remembered per display scale (100 %, 150 % …).
* **Your buttons**: each button is *always shown*, *opens on hover* or *hidden*, and rows are dragged to reorder (one-click reset). Optional text labels next to icons, layout name or icon only, and the Bangla/English indicator as a pill «বাংলা», short «বাং / EN», letter «অ / A» or a colour dot.
* **Modes & position**: compact (opens on hover), always expanded, or auto-hide (slides to the nearest screen edge leaving a thin strip); floating, or docked to the top / bottom / left / right edge (vertical bar on the sides). Position lock, always-on-top, hover-open and close delays, opacity, corner roundness and button spacing.
* **20 themes**: Classic (app look), «Same as the on-screen keyboard», Auto (light/dark) and the 17 on-screen keyboard themes (Clean Light, Paper, Mint, Sky, Lavender, Onyx, AMOLED, Midnight, Graphite, Sunset, Neon, Retro, Candy, Rose Garden, Ocean, Forest, Starry Night), plus a custom accent colour.
* **Settings › টপবার**: a new page with a live preview at the top (resting and on hover); every change also previews on the real bar, Cancel puts it back. Opened from Settings › আরও সুবিধা › «টপবার».
* **Right-click the bar** for quick size (with mini previews), theme, mode & position, labels, lock and always-on-top.
* **Fixed**: in Settings › আরও সুবিধা the labels and their buttons/toggles drifted out of line (rows no longer matched) — every row is now its own aligned row. Dark theme dropdowns and spin boxes showed light text on a light field — now themed.
* The bar is one painted view: background art and icons are cached, so opening/closing stays smooth.
* Tests: new `topbar` ctest (settings save/load incl. per-DPI sizes, repairs, 1.6.0 migration, button-list parser, theme registry use and contrast).

## [1.6.1] - 2026-12-29 — Redesigned on-screen keyboard: real Bangla letters, layout picker, 17 themes / নতুন অন-স্ক্রিন কীবোর্ড: আসল বাংলা অক্ষর, লেআউট বাছাই, ১৭টি থিম

### বাংলা
* **নতুন অন-স্ক্রিন কীবোর্ড** (Ctrl+Alt+O): এখন প্রতিটি কী-তে বড় করে আসল বাংলা অক্ষর (Tiro Bangla), ডান কোণে ছোট করে Shift-এর অক্ষর; Shift বা AltGr চাপলে বড় অক্ষরগুলো বদলে যায়। উপরের সারিতে বাংলা সংখ্যা ১২৩…০, গোল/আকার দেওয়া কী, নরম ছায়া, রঙিন Enter ও ভাষা-কী, আর চওড়া স্পেসবারে «মাত্রা-কী · লেআউটের নাম»।
* **লেআউট বেছে নিন কীবোর্ড থেকেই**: ফোনেটিক, প্রভাত, জাতীয়, মুনীর অপটিমা, বর্ণ, অভ্র ইজি, বিজয় (ইউনিকোড), ইউনিজয়, ইনস্ক্রিপ্ট ও ইংরেজি। কীবোর্ড সবসময় এখনকার টাইপিং লেআউট দেখায়; উপরের লেআউট-বোতাম থেকে অন্যটা বাছলে টাইপিংও সেই লেআউটে হয়। ফোনেটিকে বাংলা অক্ষর বড়, ইংরেজি অক্ষর ছোট।
* **নতুন তিনটি লেআউট**: বিজয় (ইউনিকোড), ইউনিজয় ও ইনস্ক্রিপ্ট — টুলবারের লেআউট তালিকাতেও আছে।
* **১৭টি থিম**, চার ভাগে — হালকা (পরিষ্কার সাদা, কাগজ, পুদিনা, আকাশ, ল্যাভেন্ডার), গাঢ় (অনিক্স, অ্যামোলেড কালো, মধ্যরাতের নীল, গ্রাফাইট), রঙিন (গোধূলি, নিয়ন সাইবার, পুরনো টাইপরাইটার, ক্যান্ডি), ছবির মতো (গোলাপ বাগান, সমুদ্র, সবুজ বন, তারার রাত) — আর «অটো», যা অ্যাপের আলো/অন্ধকার মেনে চলে। কী-র আকার: গোল কোণ, পিল, কাটা কোণ, সমতল। কীবোর্ডের রং-প্যালেট বোতাম আর সেটিংস › চেহারা — দুই জায়গাতেই লাইভ প্রিভিউসহ বাছাই; পছন্দ মনে থাকে। চাইলে কীবোর্ড থিমের রং সাজেশন উইন্ডোতেও নেওয়া যায়।
* বড়-ছোট করলে কীবোর্ডের অনুপাত ঠিক থাকে, ছোট আকারেও পড়া যায়; আসল কীবোর্ডে চাপলে কী জ্বলে ওঠে। আঁকা দ্রুত — কী-গুলো একবার এঁকে রাখা হয়, চাপলে শুধু সেই কী-টি নতুন করে আঁকা হয়।
* টাইপিং আগের মতোই: কীবোর্ড ফোকাস কাড়ে না, সাজেশন কাজ করে।

### English
* **Redesigned on-screen keyboard** (Ctrl+Alt+O): every key shows its real Bangla letter big and centred in Tiro Bangla (regular), with the Shift letter small at the top right; Shift and AltGr (on screen or on the physical keyboard) swap the big legends. Bangla digit row ১২৩…০, shaped keys with a soft shadow, accent Enter and language key, wide space bar labelled «মাত্রা-কী · <layout>».
* **Layout picker on the OSK**: Avro Phonetic, Probhat, National (Jatiya), Munir Optima, Borno, Avro Easy, Bijoy (Unicode output, Bijoy key positions), Unijoy, InScript and English. The OSK follows the active input layout; picking one on the OSK switches typing to it as well. Phonetic shows the Bangla letter big and the English key small.
* **New layout files**: Bijoy (Unicode), Unijoy and InScript (Bengali) — also in the toolbar's layout list.
* **17 OSK themes in four groups** — Light (Clean Light, Paper, Mint, Sky, Lavender), Dark (Dark Onyx, AMOLED Black, Midnight Blue, Graphite), Colourful (Sunset Gradient, Neon Cyber, Retro Typewriter, Candy) and Photo-style (Rose Garden, Ocean, Forest, Starry Night; procedurally drawn art, no image files) — plus «Auto» following the app's light / dark mode. Key shapes: rounded, pill, cut-corner, flat. Picked with live previews from the OSK's palette button and in Settings › Appearance; remembered. «Use the keyboard theme colours for suggestions» copies the theme's accent / background / text to the candidate window.
* Resizing keeps the keyboard's proportions and stays readable at small sizes; physical presses light up. Faster painting: the key layer is cached per size / theme / state and a press repaints only that key.
* Typing is unchanged from 1.6.0 (non-activating window, SendInput, phonetic through the engine, AltGr letters as Unicode).
* Update feed: the Linux entry is no longer moved to Windows/macOS-only releases (it points at 1.2.0, the last release with Linux packages).
* Tests (Linux `ctest`): new `osk` test — all 47 keys (normal and Shift) have a legend in every OSK layout, the layout files are loadable, theme ids/groups and legend contrast (WCAG ≥ 4.5 for letters, ≥ 3 for small legends and accent keys).

## [1.6.0] - 2026-12-29 — Compact toolbar, on-screen keyboard, spell check everywhere, recent sentences, backup, word manager, layout editor, appearance, optional Google / Gemini suggestions, new installer / কমপ্যাক্ট টুলবার, অন-স্ক্রিন কীবোর্ড, সব অ্যাপে বানান যাচাই, সাম্প্রতিক বাক্য, ব্যাকআপ, শব্দ ম্যানেজার, লেআউট এডিটর, চেহারা, ঐচ্ছিক Google / Gemini সাজেশন, নতুন ইনস্টলার

### বাংলা
* **নতুন কমপ্যাক্ট টুলবার**: আগের চেয়ে ছোট (১০০%-এ ২৬ px উঁচু) — শুধু মাইক, «বাংলা / English» বোতাম আর মেনু। মাউস আনলে ডান দিকে মসৃণভাবে খুলে বাকি বোতাম দেখায়: লেআউট, বিরতি (মাত্রা-কী সাময়িক বন্ধ), ক্লিপবোর্ড, অন-স্ক্রিন কীবোর্ড, ভয়েস নোটপ্যাড, সেটিংস ও বন্ধ; মাউস সরালে ১ সেকেন্ডে আবার ছোট হয় (মেনু খোলা থাকলে নয়)। সেটিংসে «টপবার: কমপ্যাক্ট / সবসময় পুরো»।
* **অন-স্ক্রিন কীবোর্ড** (Ctrl+Alt+O, টুলবার ও ট্রে মেনু): সবসময় উপরে, বড়-ছোট করা যায়, ফোকাস কাড়ে না — ক্লিক করলে যে অ্যাপে লিখছেন সেখানেই লেখা যায়। ফনেটিকে ইংরেজি কী-র সাথে বাংলা ইঙ্গিত, ফিক্সড লেআউটে (প্রভাত, জাতীয় …) বাংলা অক্ষর, Shift ও AltGr; আসল কীবোর্ডে চাপলে কী-টি জ্বলে ওঠে; সাজেশনও কাজ করে। জায়গা ও আকার মনে রাখে।
* **বানান যাচাই, যেকোনো অ্যাপে**: সাজেশন তালিকায় অচেনা বাংলা শব্দের নিচে লাল ঢেউ, আর «বানান» চিহ্নসহ সঠিক রূপ (যেমন দীন → দিন)।
* **সাম্প্রতিক বাক্য**: আগে লেখা বাক্যের প্রথম শব্দগুলো লিখে Space দিলে বাকিটা «বাক্য» চিহ্নসহ সাজেশনে আসে, Tab-এ বসে (শেষ ৫০০টি, শুধু এই কম্পিউটারে, পাসওয়ার্ডের ঘর থেকে কখনো নয়; বন্ধ করা ও মুছে ফেলা যায়)।
* **সাম্প্রতিক শব্দ আগে**: শুধু কতবার নয়, কত সম্প্রতি লিখেছেন সেটাও সাজেশনের ক্রমে গোনা হয়।
* **শব্দ ম্যানেজার**: শেখা শব্দ খুঁজুন, «কতবার» বদলান, «শেষ ব্যবহার» দেখুন, মুছুন, সব মুছুন, ইমপোর্ট / এক্সপোর্ট।
* **ব্যাকআপ ও রিস্টোর**: শেখা শব্দ (শব্দে শব্দে, কতবার ও কবে), অটো-কারেক্ট, স্নিপেট, ভয়েস ম্যাপিং, সাম্প্রতিক বাক্য, নিজের লেআউট ও সব সেটিংস একটি `.matrakibackup` ফাইলে; নতুন কম্পিউটারে ইমপোর্ট করলেই সব ফিরে আসে।
* **ভয়েস ম্যাপিং**: «আমার ইমেইল» বললে আপনার ইমেইল ঠিকানা লেখা হবে — নিজের শব্দ ও লেখা যোগ করুন (ভয়েস টাইপিং ও নোটপ্যাডে)।
* **লেআউট এডিটর**: নিজের ফিক্সড লেআউট বানান বা কোনো লেআউট কপি করে বদলান — প্রতিটি কী-র সাধারণ / Shift / AltGr লেখা, সাথে কীবোর্ড প্রিভিউ; সংরক্ষণ করলেই লেআউট তালিকায় আসে।
* **চেহারা**: সাজেশন উইন্ডো ও টুলবারের রং, লেখার আকার, কোণ ও স্বচ্ছতা, ৭টি থিম প্রিসেট, সাথে সাথে প্রিভিউ।
* **ঐচ্ছিক অনলাইন সাজেশন (দুটিই ডিফল্টভাবে বন্ধ)**: Google Input Tools-এর বাংলা বানান («G» চিহ্ন), আর নিজের API key দিয়ে Gemini — পরের শব্দ («AI» চিহ্ন) ও Ctrl+Alt+G-তে সিলেক্ট করা লেখার বানান-ব্যাকরণ ঠিক করা। চালু করার সময় গোপনীয়তার কথা লেখা থাকে; পাসওয়ার্ডের ঘরে কিছু পাঠানো হয় না; ধীর হলে টাইপিং আটকায় না; key এই Windows ব্যবহারকারীর জন্য এনক্রিপ্ট করা (DPAPI) এবং ব্যাকআপে যায় না।
* **নতুন ইনস্টলার**: হালকা, পরিষ্কার নকশা — বাঁ পাশে ধাপগুলো (স্বাগতম · অপশন · ইনস্টল · শেষ), Tiro Bangla-য় বাংলা; ফোল্ডার, ডেস্কটপ শর্টকাট, Windows-এর সাথে চালু, স্বয়ংক্রিয় আপডেট ও অন-স্ক্রিন কীবোর্ডের অপশন এক পাতায়।
* **দ্রুততর**: বানানের শব্দ-তালিকা পেছনে লোড হয়, লেআউট তালিকা ক্যাশ হয়, নতুন উইন্ডোগুলো প্রথম ব্যবহারে তৈরি হয়; অনলাইন অনুরোধ কখনো কী-বোর্ড হুকের ভেতরে নয়।

### English
* **Compact toolbar** (26 px high at 100 %): mic · «বাংলা / English» pill · menu. Hovering expands it smoothly to the right with layout, pause (MatraKi steps aside completely), clipboard, on-screen keyboard, voice notepad, settings and close; it collapses 1 s after the mouse leaves (never while a menu is open). Settings › «টপবার: কমপ্যাক্ট (হোভারে খোলে) / সবসময় পুরো», compact by default. Right-click the pill for the layout list.
* **On-screen keyboard** (Ctrl+Alt+O, toolbar, tray, logo menu): floating, resizable, always on top and non-activating (WS_EX_NOACTIVATE, MA_NOACTIVATE), so clicks type into the focused app. Phonetic shows English keys with Bangla hints; fixed layouts show their Bangla letters with Shift / AltGr; physical presses light up. Keys go through the MatraKi engine (suggestions keep working); AltGr letters of fixed layouts are typed as Unicode. Position and size are remembered.
* **Spell check everywhere**: unknown Bangla words get a red wavy line in the suggestion window, with corrections (one edit away, classic ি/ী, ু/ূ, ন/ণ, শ/ষ/স confusions first) offered as candidates marked «বানান». The word list loads on a worker thread.
* **Recent sentences**: the last 500 sentences are kept locally (never from password fields) and the rest of a sentence is offered after its first words (Space → Tab); viewable, can be switched off and cleared.
* **Recent words**: suggestion ranking now uses frequency plus a recency boost (fades over ~2 weeks); the word list stores last use (old 2-column files still load).
* **Word manager**: search, edit counts in place, last-used column, delete, clear, import / export.
* **Backup / restore** (`.matrakibackup` JSON): learned words with counts and last use, riti's remembered choices, auto-correct, snippets, speech map, recent sentences, own layouts and all settings. The Gemini key is never included.
* **Speech mapping**: own spoken phrase → text replacements for voice typing and the voice notepad, with an editor.
* **Layout / encoder editor**: create or copy-and-edit a fixed layout (Normal / Shift / AltGr / Shift+AltGr per key) with a live keyboard preview; saved as layout JSON in the user layouts folder, validated, listed at once.
* **Appearance**: accent, background and text colour, font size, corner radius and opacity of the suggestion window (and toolbar pill / background), 7 presets, live preview.
* **Optional online suggestions — both OFF by default, explicit opt-in with a privacy note**: Google Input Tools (`inputtools.google.com`, only the Banglish word being typed is sent; results marked «G», 1.2 s timeout, cache) and Google Gemini with the user's own API key (next-word suggestions marked «AI», debounced; Ctrl+Alt+G fixes the spelling / grammar of the selected text). Never used in password fields (ES_PASSWORD / accessibility "protected"), never inside the keyboard hook, never blocking typing. The key is stored with Windows DPAPI.
* **New installer**: light, minimal Inno Setup wizard with a step sidebar, Bangla in Tiro Bangla, one options page (folder, desktop shortcut, start with Windows, automatic updates, on-screen keyboard). Uninstall key `MatraKi Keyboard_is1` and the silent flags used by the auto-updater are unchanged.
* **Performance**: background spell-list load, cached layout list, dialogs created on first use, sentence history saved outside the hook.
* Tests (Linux, `ctest`): new `smart-features` test — recency ranking, recent sentences, speech map, backup round trip, layout JSON validation, Google / Gemini parsing from fixtures (no network), spelling corrections, secret store; timing checks only with `MATRAKI_PERF=1`.

## [1.5.1] - 2026-12-29 — Suggestions can be picked again (click, numbers, arrows), compact suggestion list, typing fixes / সাজেশন আবার বাছা যায় (ক্লিক, নম্বর, তীর), ছোট সাজেশন তালিকা, টাইপিং ঠিক

### বাংলা
* **সাজেশন বাছাই ঠিক হয়েছে**: সাজেশনের উপর মাউস দিয়ে **ক্লিক** করলেই বসে যায় (যে অ্যাপে লিখছেন তার ফোকাস সরে না), **১–৯ নম্বর** চাপলে সেই সাজেশন, **↑/↓ বা ←/→** দিয়ে বেছে **Enter / Tab / Space** — বাছাই করা সাজেশনটি পরিষ্কারভাবে রঙিন দেখায়। আগে সাজেশন জানালায় ক্লিক কাজই করত না।
* **ছোট, গোছানো সাজেশন তালিকা**: এখন উপর-নিচে তালিকা (সর্বোচ্চ ৮টি), লম্বা লেখা ~৬০ অক্ষরে "…" দিয়ে ছোট করা (স্নিপেটের নাম যেমন (!salam) দেখা যায়), Tiro Bangla ১১ pt, ঠিক কার্সরের নিচে এবং সবসময় স্ক্রিনের ভেতরে। চাইলে সেটিংসে এক সারির (পাশাপাশি) তালিকা।
* **শুধু "!" লিখলে আর পুরো সালাম বসে যায় না**: "!" টাইপ করলে স্নিপেটের তালিকা দেখায়, কিন্তু লেখায় শুধু "!" থাকে; Space চাপলে "!"-ই থাকে, নম্বর/ক্লিক/Enter দিয়ে বাছলে তবেই স্নিপেট বসে। "!" লিখে মুছে ফেলার পরের শব্দ আর ভুল করে স্নিপেট হয়ে যায় না।
* **সংখ্যা লেখা যায়**: ১৫০০, ২০২৬-এর মতো সংখ্যার মাঝের অঙ্ক আর সাজেশন বাছাই হিসেবে হারিয়ে যায় না; "=১২+৩০" হিসাবেও অঙ্ক ঠিকমতো লেখা হয়।
* **লেখা মুছে যাওয়ার সমস্যা ঠিক**: শব্দের মাঝে অন্য অ্যাপে গেলে, মাউসে অন্য জায়গায় ক্লিক করলে, Ctrl+V / Ctrl+Z / Home / End চাপলে বা ক্লিপবোর্ড/ইমোজি থেকে কিছু বসালে আগের লেখা আর ভুল করে মুছে যায় না।
* **হঠাৎ বন্ধ হওয়া ঠিক**: ইংরেজি শব্দ বা ১লা/৳৫০০ ধরনের সাজেশনে শেষের দিকের সাজেশন বাছলে মাত্রা-কী বন্ধ হয়ে যেত — এখন আর হয় না।
* **অন্যান্য**: Ctrl/Shift "আটকে" থাকলে বাংলা টাইপ বন্ধ হয়ে যাওয়া ঠিক; ক্লিপবোর্ড/ইমোজি শর্টকাট ব্যবহারের পর অক্ষর ভুল আসা ঠিক; Windows-এর অনুমতি (UAC) চাওয়ার সময় স্বয়ংক্রিয় আপডেট আর টাইপিং আটকে রাখে না; ভয়েস/স্নিপেটের সাময়িক পেস্ট আর ক্লিপবোর্ড ইতিহাসে জমে না।

### English
* **Root cause — suggestions could not be selected**: the suggestion window was a passive tooltip made of two text labels with no mouse handling at all, so clicking a suggestion did nothing. It is now a real non-activating candidate window (Qt::Tool + WindowDoesNotAcceptFocus, WS_EX_NOACTIVATE, WM_MOUSEACTIVATE → MA_NOACTIVATE): a click commits the suggestion through the existing SendInput path into the app that has the caret, without taking focus. Number keys 1–9 (top row and number pad), ↑/↓ and ←/→, Enter / Tab / Space all select; the highlighted row is drawn filled in the accent colour.
* **Snippet input fixed**: typing "!" (or ":" / "@") typed the full first snippet into the app at once, ↑/↓ then typed the *display* text including "(!olikum)", and "!" + Space inserted the salam snippet. The app now shows what was typed ("!sal") until a candidate is chosen; a lone trigger highlights nothing so Space keeps a plain "!". "!" + Backspace no longer leaves stale snippet candidates that turned the next ordinary word into a snippet.
* **Compact window**: vertical list by default (max 8 rows, long texts elided at ~60 characters on grapheme boundaries with the "(trigger)" kept), Tiro Bangla Regular 11 pt, placed at the caret (GetGUIThreadInfo, then the accessibility caret for Chrome/Edge/Word/Electron), flipped above when there is no room below, always kept on the screen. Horizontal option in Settings. The window is updated outside the keyboard hook, so caret lookups can never make Windows drop the hook.
* **Crash fix**: candidates the front-end adds in front of riti's own (English words, ordinals, ৳ amounts) shifted the index sent to riti; picking one of the last ones indexed past riti's list and aborted the app (panic = abort). The index is now mapped to riti's own list, and riti bounds-checks it.
* **Number keys**: 1–9 select only when there is a real choice and the word has no digits yet, so numbers such as 1500 can be typed; in "=" math they are always typed.
* **No more deleted text**: a word in progress is now forgotten (left as typed, no backspaces sent) when the foreground window changes, the mouse is clicked anywhere outside the suggestion window (low-level mouse hook), Ctrl/Alt/Win shortcuts or Home/End/PgUp/PgDn/Delete are pressed, or a key the engine does not take is typed. Per-app language switching and layout changes no longer send the commit keys into the newly focused app.
* **Hook robustness**: a modifier whose key-up was lost no longer counts as held for ever (1.5.0 then ignored every key as Ctrl+key); characters come from ToUnicodeEx with a clean key state and the target app's keyboard layout (MatraKi's own stale thread state could turn letters into control characters after a Ctrl+Alt tool shortcut; dead keys are untouched); key-ups of swallowed keys (Enter, Tab, digits) are swallowed too.
* **Auto-updater**: the silent installer is started from a worker thread; ShellExecuteEx waiting for the UAC answer on the GUI thread froze the keyboard hook and stalled typing in every app.
* **Clipboard history**: MatraKi's own temporary clipboard use (voice typing paste fallback, long snippets/emoji) and the restore afterwards are no longer recorded as user copies.
* Tests (Linux, `-DMATRAKI_BUILD_TESTS=ON`, `ctest`): candidate rules and text shortening, and the shared input core (riti index guard, snippet state, raw "!" commit, math digits).

## [1.5.0] - 2026-12-29 — Crash fixes, বাং/EN toggle, compact windows, automatic updates / ক্র্যাশ ঠিক, বাং/EN বাটন, ছোট উইন্ডো ও স্বয়ংক্রিয় আপডেট

### বাংলা
* **ক্র্যাশ ঠিক করা হয়েছে**: কিছু বাংলা শব্দ (যেমন অটো-কারেক্ট তালিকার শব্দ) লেখার সাথে সাথে মাত্রা-কী বন্ধ হয়ে যেত — এখন আর হয় না। ইউজার ফোল্ডার না থাকলে বা সেটিংস ফাইল নষ্ট হলেও অ্যাপ আর বন্ধ হয় না।
* **বাংলা ↔ English বদল এখন সবসময় কাজ করে**: টুলবারে নতুন **বাং/EN** বাটন, ট্রে আইকনে বাম-ক্লিক করলেই বদল, আর Ctrl+Space (চাইলে F12 বা দুটোই — সেটিংসে)। কিছুক্ষণ পর শর্টকাট কাজ না করার সমস্যা ঠিক করা হয়েছে, আর মাত্রা-কী-র নিজের উইন্ডো খুললে ভাষা আর নিজে থেকে উল্টে যায় না।
* **ছোট ও গোছানো উইন্ডো**: সেটিংস, About, লেআউট দেখার উইন্ডো আর পুরো স্ক্রিন ঢেকে দেয় না (১০৮০p ও ১৫০% স্কেলেও ঠিকমতো আঁটে)। লেআউট চার্ট এখন পরিষ্কার (Tiro Bangla, ২× রেজোলিউশন)। সেটিংসে ইন্টারফেসের আকার: ছোট / সাধারণ / বড়।
* **স্বয়ংক্রিয় আপডেট**: নতুন সংস্করণ এলে মাত্রা-কী নিজেই ব্যাকগ্রাউন্ডে ডাউনলোড করে, SHA-256 মিলিয়ে যাচাই করে, চুপচাপ ইনস্টল করে আবার চালু হয় — ব্রাউজার বা বারবার ক্লিক লাগে না (Windows প্রথমবার একবার অনুমতি চাইতে পারে)। Microsoft Store সংস্করণ Store থেকেই আপডেট হয়।
* **আরও ভালো সাজেশন**: বাংলা উইকিপিডিয়ার আসল লেখা থেকে শব্দের ব্যবহার ও পরের শব্দের পরিসংখ্যান যোগ হয়েছে, অভিধানে প্রায় ২০,০০০ নতুন শব্দ। Space চাপার পর পরের শব্দের সাজেশন (Tab দিয়ে বসান)।
* **ভয়েস নোটপ্যাডে বানান-চিহ্ন**: অচেনা বাংলা শব্দের নিচে লাল ঢেউ দাগ।
* **স্নিপেট**: খোঁজা যায়, আর ফাইল থেকে ইমপোর্ট / ফাইলে এক্সপোর্ট করা যায়।

### English
* **Crash fixes in the phonetic engine (riti)**: typing a word whose auto-correct entry is already Bangla made the converter slice inside a UTF-8 character and panic, which aborted the whole app; such entries are now used as-is. A missing/read-only user folder or a corrupt selection/auto-correct file no longer aborts either.
* **Reliable Bangla/English switching**: new **বাং/EN** toolbar button, left-click on the tray icon toggles, and the hotkey can be Ctrl+Space, F12 or both (Settings). The keyboard hook is re-installed every 20 s so Windows can no longer silently drop it, and per-app language memory ignores MatraKi's own windows (opening Settings no longer flips the language).
* **Compact windows**: dialogs are capped at 78 % × 82 % of the screen (About 520×600, Settings 880×600), menus use 32 px rows, layout charts re-rendered at 2× in Tiro Bangla, and a Compact / Normal / Large interface-size option.
* **Automatic updates (setup.exe installs)**: the new release is downloaded in the background, its size and SHA-256 checked against `…-windows-SHA256SUMS.txt`, installed silently (Inno Setup) and MatraKi restarts. Windows may ask for UAC approval once. Off in the Microsoft Store (MSIX) build. Users on 1.4.0 still see the normal update prompt for this one release; automatic updates start from 1.5.0.
* **Better suggestions**: word frequencies and next-word pairs from the Bangla Wikipedia (CC BY-SA 4.0, see `data/LICENSE-bn-corpus.md`), ~19,800 new dictionary words, optional next-word suggestions after Space (Tab inserts).
* **Spell underline** in the voice notepad for unknown Bangla words.
* **Snippets**: search, import and export.
* CI: every Windows release now carries `MatraKi-Keyboard-<ver>-windows-SHA256SUMS.txt`, and the Windows update feed is written only after the packages are uploaded.

## [1.4.0] - 2026-12-28 — Clipboard history, emoji & symbols, convert selected text, smarter suggestions, Microsoft Store build / ক্লিপবোর্ড ইতিহাস, ইমোজি ও চিহ্ন, সিলেক্ট করা লেখা রূপান্তর, স্মার্ট সাজেশন, Microsoft Store

### বাংলা
* **ক্লিপবোর্ড ইতিহাস** (Ctrl+Alt+V): শেষ ৩০টি কপি করা লেখা এক জায়গায় — খুঁজুন, ↑/↓ দিয়ে বেছে Enter চাপলে পেস্ট, Ctrl+P দিয়ে পিন, Del দিয়ে মুছুন। ডান-ক্লিকে "বিজয় ↔ ইউনিকোড করে পেস্ট" ও "বাংলিশ → বাংলা করে পেস্ট"। সবসময় সাধারণ লেখা (ফরম্যাট ছাড়া) পেস্ট হয়। শুধু এই কম্পিউটারের মেমরিতে থাকে (পিন করা লেখা ছাড়া কিছু সংরক্ষণ হয় না), পাসওয়ার্ড ম্যানেজারের লেখা রাখা হয় না, এক ক্লিকে সব মুছে ফেলা যায়।
* **ইমোজি ও বাংলা চিহ্ন** (Ctrl+Alt+E): ৳ । ॥ ঃ ঁ ং ৎ, বাংলা সংখ্যা ০–৯, ১ম/২য়, ZWJ/ZWNJ আর প্রচলিত ইমোজি — বাংলা বা ইংরেজিতে খুঁজুন (টাকা, দাঁড়ি, হাসি, love…), ক্লিক বা Enter চাপলে কার্সরে বসে যায়; সম্প্রতি ব্যবহৃতগুলো আগে থাকে।
* **যেকোনো অ্যাপে সিলেক্ট করা লেখা রূপান্তর**: লেখা সিলেক্ট করে Ctrl+Alt+B চাপলে বিজয় (SutonnyMJ) ↔ ইউনিকোড (দিক নিজেই বোঝে), Ctrl+Alt+P চাপলে বাংলিশ → বাংলা (kemon acho → কেমন আছো) — সেখানেই বদলে যায়, আপনার ক্লিপবোর্ড আগের মতো থাকে।
* **অ্যাপ অনুযায়ী ভাষা মনে রাখা**: কোন অ্যাপে বাংলা আর কোনটিতে English লেখেন মাত্রা-কী মনে রাখে — অ্যাপ বদলালে নিজেই বাংলা/English বদলে নেয় (সেটিংসে বন্ধ করা যায়)।
* **আরও স্মার্ট সাজেশন — "আমার শব্দ"**: আপনি যে বাংলা শব্দ বেশি লেখেন তা শিখে সাজেশনে আগে দেখায়। তালিকা দেখা, খোঁজা, যোগ/মুছে ফেলা, এক্সপোর্ট/ইমপোর্ট করা যায়; শেখা বন্ধও করা যায়। সব কিছু শুধু এই কম্পিউটারে।
* **স্নিপেট এডিটর**: নিজের শর্টকাট বানান — বাংলা মোডে !addr লিখে Space চাপলেই পুরো ঠিকানা (একাধিক লাইনও)। Windows-এ নিজের স্নিপেট আগে কাজ করত না, এখন করে।
* **স্বাগত গাইড ও শর্টকাট তালিকা**: প্রথমবার চালালে ছোট বাংলা গাইড; Ctrl+Alt+K চাপলে খোঁজা যায় এমন সব শর্টকাটের তালিকা।
* **সব শর্টকাট বদলানো যায়**: সেটিংসের নতুন "শর্টকাট" কার্ডে প্রতিটি টুলের শর্টকাট চাপ দিয়ে বদলান (Backspace = বন্ধ); Ctrl+Space ও ভয়েস শর্টকাটের সাথে মিলে গেলে সাথে সাথে সতর্ক করে।
* **ভয়েস টাইপিংয়ের আগে অনুমতি**: প্রথমবার পরিষ্কার করে জানায় যে মাইক চালু থাকলে শুধু তখনই অডিও Google-এর স্পিচ সার্ভিসে যায়; সেটিংস থেকে অনুমতি তুলে নেওয়া যায়।
* **ভয়েস অডিও এখন এনক্রিপ্টেড (HTTPS) সংযোগে যায়।**
* **Microsoft Store-এর জন্য প্রস্তুত**: MSIX প্যাকেজ (Store থেকে আপডেট, Windows-এর Startup অপশন)।

### English
* **Clipboard history** (Ctrl+Alt+V): the last 30 copied texts in a Win+V-like popup next to the caret — type to search, ↑/↓ + Enter to paste, Ctrl+P pin, Del remove, "clear all" keeps pinned items. Right-click to paste converted (Bijoy ↔ Unicode, Banglish → Bangla). Always pastes plain text. Private by design: kept in memory only (only pinned items are saved locally), never synced; content flagged by its owner as private (`ExcludeClipboardContentFromMonitorProcessing`, `CanIncludeInClipboardHistory = 0`, `Clipboard Viewer Ignore` — password managers) is never recorded; can be switched off.
* **Emoji & Bangla symbols picker** (Ctrl+Alt+E): ৳ । ॥ ঃ ঁ ং ৎ, Bangla digits and ordinals, ZWJ/ZWNJ, quotes/dashes/maths/currency and ~90 common emoji, searchable by Bangla and English keywords, keyboard navigable, recently used first; inserted with Unicode SendInput.
* **Convert the selected text in any app**: Ctrl+Alt+B = Bijoy (SutonnyMJ ANSI) ↔ Unicode with the direction auto-detected; Ctrl+Alt+P = Banglish → Bangla using the dictionary-backed phonetic engine (URLs, e-mails, paths and existing Bangla are left alone). Copies the selection, converts and pastes it back, then restores your clipboard; the round trip is not recorded in the history.
* **Per-app language memory**: remembers বাংলা/English per program (by executable name) and switches automatically when you change apps (EVENT_SYSTEM_FOREGROUND, no polling). Toggle in Settings.
* **Smarter suggestions — "My words"**: a local frequency list of the Bangla words you commit (`user-words.tsv` in %APPDATA%\matraki-keyboard); when riti has no remembered choice, the candidate you type most often is pre-selected. View/search/add/delete, export/import, clear, and a privacy switch that also stops next-word learning.
* **Snippet editor** for the `!shortcut` text expander (multi-line supported, JSON escapes understood, your snippets ranked above the built-in ones). Fixed: custom snippets were never read on Windows (the engine looked in `$HOME`).
* **Welcome guide** on first start of 1.4 (Bangla, with the shortcuts) and a searchable **keyboard-shortcuts sheet** (Ctrl+Alt+K, logo menu, tray).
* **Every tool shortcut is configurable** in a new Settings card (press the keys to record, Backspace turns it off) with live conflict checks against Ctrl+Space, the voice shortcut and each other; a tray warning names any shortcut another program already holds. Settings reorganised: "স্মার্ট টাইপিং" and "শর্টকাট" cards, website/update links moved to the footer.
* **Voice typing consent**: before the first session MatraKi explains that audio goes to Google's speech service only while the mic is on (withdrawable in Settings) — required for the Microsoft Store (policy 10.5).
* **Voice audio is now sent over HTTPS** (it used plain HTTP to the speech endpoint).
* **Microsoft Store (MSIX) build**: CI now also produces `MatraKi-Keyboard-1.4.0-store.msix` (unsigned, for Partner Center upload) and a self-signed sideload test package. In the packaged build the self-updater is off (the Store updates the app) and "Start with Windows" uses the package StartupTask instead of the Run key.
* All new windows use the light Fluent design (dark/Auto kept) and Tiro Bangla Regular for every Bangla glyph — no bold Bangla anywhere (also removed the semibold from the Voice card title).

## [1.3.2] - 2026-12-28 — Direct voice typing, clean light design, one-click updates / সরাসরি ভয়েস টাইপিং, নতুন হালকা ডিজাইন ও এক-ক্লিক আপডেট

### বাংলা
* **যেখানে কার্সর, সেখানেই ভয়েস টাইপিং**: টুলবারের মাইক বাটন বা Ctrl+Shift+Space চাপলেই সাথে সাথে শোনা শুরু — বড় উইন্ডো আর খোলে না। Notepad, Chrome, Word, WhatsApp-সহ যেকোনো অ্যাপে কার্সরের জায়গায় বলা কথা সরাসরি লেখা হয়। আবার চাপলে, Esc চাপলে বা ১৫ সেকেন্ড চুপ থাকলে বন্ধ হয়।
* **ছোট ভাসমান পিল**: কার্সরের পাশে ছোট একটি পিল দেখায় — মাইকের লেভেল, "শুনছি… / লিখছি…", বাংলা/EN বদলানোর চিপ ও থামানোর বাটন। এটি কখনো ফোকাস কেড়ে নেয় না।
* **ক্লিপবোর্ড অক্ষত**: লেখা সরাসরি ইউনিকোড কী হিসেবে টাইপ হয় (বাংলা, ইমোজি সব), তাই আপনার কপি করা জিনিস হারায় না। কোনো অ্যাপ লেখা না নিলে সেটিংসে "পেস্ট" পদ্ধতি আছে।
* **ভয়েস কমান্ড**: "দাঁড়ি" → ।, "কমা" → ,, "প্রশ্নবোধক" → ?, "নতুন লাইন" → Enter, "মুছে ফেলো" → শেষ অংশ মুছে যায় (ইংরেজিতে full stop, comma, question mark, new line, delete that)।
* **ভয়েস সেটিংস**: ভাষা, সরাসরি লেখা বা নোটপ্যাড, লেখার পদ্ধতি, শর্টকাট, কত সেকেন্ড চুপ থাকলে বন্ধ হবে, শুরু/শেষের ছোট শব্দ। লম্বা লেখার জন্য "ভয়েস নোটপ্যাড" ট্রে ও মেনুতে আছে (অটো-পেস্ট চালু)।
* **নতুন আধুনিক হালকা ডিজাইন**: Windows 11-এর মতো পরিষ্কার সাদা চেহারা ডিফল্ট, একটি নীল অ্যাকসেন্ট, পাতলা বর্ডার, ছোট ও মিনিমাল টুলবার (লোগো · লেআউট · মাইক · সেটিংস · বন্ধ)। ডার্ক থিম ও "Auto (Windows অনুসরণ)" আগের মতোই আছে।
* **সব বাংলা লেখা Tiro Bangla ফন্টে**: টুলবার, মেনু, সেটিংস, ট্রে, সাজেশন পপআপ সব জায়গায়; ভুয়া বোল্ড আর ঝাপসা লেখা নেই, যুক্তাক্ষর (ক্ষ, ন্ত্র, স্ক্র) সঠিক।
* **আপডেট সত্যিই কাজ করে**: GitHub থেকে লাইভ সর্বশেষ সংস্করণ ও তার আসল পরিবর্তন-তালিকা দেখায়; "এখনই আপডেট করুন" চাপলে প্রোগ্রেস বারসহ ডাউনলোড (বাতিল করা যায়), আকার যাচাই, তারপর ইনস্টলার নিজেই চলে, মাত্রা-কী বন্ধ হয়ে আপডেট শেষে আবার চালু হয়। ইন্টারনেট না থাকলে ভুল করে "সর্বশেষ আছে" না বলে পরিষ্কার কারণ ও "আবার চেষ্টা করুন" দেখায়। দিনে একবার নিজে থেকে চেক করে ট্রে নোটিফিকেশন দেয়।

### English
* **Direct voice typing at the cursor**: the toolbar mic and Ctrl+Shift+Space (configurable) start listening instantly — no big dialog. Recognised phrases are typed straight into the focused field of any app (Notepad, Chrome, Word, WhatsApp desktop…). Press again, Esc (low-level hook only while listening), the pill's stop button, or 15 s of silence (configurable) to stop. If you click into another text field while listening, the next phrase goes there; MatraKi's own windows are skipped.
* **Floating, non-activating pill** next to the text caret (GetGUIThreadInfo, then the accessibility caret for Chrome/Word/Electron, DPI-converted; bottom-centre fallback): live level bars, status (শুনছি… / লিখছি… / errors in Bangla), বাংলা/EN chip and stop button. WS_EX_NOACTIVATE + WM_MOUSEACTIVATE → MA_NOACTIVATE, so clicking it never takes focus. Repaints only while listening.
* **Clipboard untouched**: text is injected with SendInput KEYEVENTF_UNICODE (Bangla, surrogate pairs, "\n" → Enter); a clipboard-paste method (which restores your clipboard) is available for apps that reject Unicode injection. Injected keys carry an 'MKVT' dwExtraInfo marker and are ignored by the phonetic keyboard hook; a half-typed phonetic word is committed first.
* **Voice commands** (whole phrase or trailing word): দাঁড়ি/full stop → । or ., কমা/comma, প্রশ্নবোধক/question mark, নতুন লাইন/new line, মুছে ফেলো/delete that (backspaces the last typed phrase). Unit-tested parser (`-DMATRAKI_BUILD_TESTS=ON`).
* **Faster phrase ends**: 0.1 s VAD frames, phrase ends after ~0.7 s of silence. Capture/VAD/recognition moved into a shared `VoiceRecognizer`; one session at a time, resources freed on stop/exit. Start/stop sound cue (optional).
* **Voice settings**: language (bn-BD default), direct typing vs notepad, Unicode vs paste, shortcut, auto-stop seconds, sound cue. The old dialog lives on as **Voice Notepad** (tray / logo menu) with auto-paste on by default.
* **Modern, minimal light design**: Fluent-style light theme as the default (white surfaces, hairline borders, 8–10 px radii, one Windows-blue accent), slimmer toolbar (logo · layout chip · mic · settings · close; the "MatraKi" label is optional), flat menus, three-column Settings with a Voice card, redesigned notepad and update dialog; dark theme and Auto (follows Windows) kept. Light-weight: no gradients or blur effects, no idle animations; the Linux theme probe runs every 15 s instead of spawning processes every 3.5 s.
* **Tiro Bangla everywhere**: every Bengali glyph (toolbar, menus, tray, tooltips, message boxes, Settings, pill, notepad, updater, candidate popup) comes from the bundled Tiro Bangla; Latin stays Segoe UI (Variable). All bold/semibold requests are removed (Tiro Bangla has no bold face — that caused the smeared faux-bold text).
* **Real one-click updater**: reads the newest desktop release live from the GitHub Releases API (skipping android-* tags and releases whose installer is not uploaded yet) with the website feed as fallback, shows that version's actual release notes, and on "এখনই আপডেট করুন" downloads `MatraKi-Keyboard-<ver>-windows-setup.exe` with a cancelable progress bar, verifies its size, runs it elevated with `/SILENT /CLOSEAPPLICATIONS /RESTARTAPPLICATIONS /relaunch=1` and quits; the installer relaunches MatraKi. Network failures show the real reason in Bangla with Retry instead of claiming "latest". Optional automatic check once a day with a tray notification.
* Settings header no longer shows the stale "v1.2.0 · Onyx AI Edition".

## [1.3.1] - 2026-12-28 — Windows display scaling & layout menu fixes / উইন্ডোজ স্কেলিং ও লেআউট মেনু ঠিক

### বাংলা
* **কমপ্যাক্ট টুলবার**: 125%–200% ডিসপ্লে স্কেলিং-এ ভাসমান টুলবার আর বিশাল হয়ে যায় না — সব স্কেলিং-এ আগের মতোই ছোট ও পরিপাটি।
* **আইকন পুরোপুরি দেখা যায়**: টুলবার ও লেআউট মেনুর আইকন আর অর্ধেক কাটা পড়ে না; উচ্চ রেজোলিউশনে ঝকঝকে।
* **লেআউট মেনু ঠিক হয়েছে**: নামহীন ফাঁকা সারিগুলো আর নেই, প্রতিটি লেআউটের নাম দেখা যায়; বাংলা লেখা Windows-এর Nirmala UI / Tiro Bangla ফন্টে স্পষ্ট দেখায়।
* **লেআউট বদলালে সত্যিই বদলায়**: মেনু থেকে লেআউট বাছাই করলে সাথে সাথে টাইপিং-এ সেই লেআউট কাজ করে।
* **সঠিক জায়গায় সাজেশন পপআপ**: স্কেলিং চালু থাকলেও শব্দ সাজেশন কার্সরের ঠিক নিচে আসে।
* **অ্যাপ আইকন**: MatraKi.exe, স্টার্ট মেনু, ডেস্কটপ শর্টকাট, টাস্কবার, ট্রে ও ইনস্টলারে মাত্রা-কী-এর নিজস্ব আইকন।
* **আপডেট চেক কাজ করে**: HTTPS-এর জন্য OpenSSL প্যাকেজে যুক্ত করা হয়েছে।
* **দ্রুত ও স্থিতিশীল**: চালুর সময় ১২০ MB ডেটা ফাইল আর পড়া হয় না, মেনু বারবার রিপেইন্ট হয় না, বন্ধ করার সময় ক্র্যাশ ঠিক করা হয়েছে।

### English
* **Compact toolbar on scaled displays**: the floating toolbar no longer grows 1.5–2x at 125–200 % Windows scaling; it keeps its 100 % physical size on every monitor (re-applied when moved to a monitor with another scale).
* **Icons drawn in full**: toolbar and menu icons were clipped to their top-left part at fractional scaling (pixmaps tagged with the device pixel ratio but allocated at logical size). They are now rendered in device pixels and are complete and sharp.
* **Layout menu fixed**: the blank rows were MatraKi's own data files (dictionary, AI model, autocorrect…) that sit next to the layouts on Windows and were parsed as layouts. Only real layouts are listed now, and a bogus saved layout falls back to Avro Phonetic. Bangla text uses Nirmala UI / bundled Tiro Bangla as fallback (no faux-bold rendering).
* **Choosing a layout really switches typing** on Windows (the system-wide engine used to keep the start-up layout); only the active layout is ticked.
* **Candidate popup at the caret** on scaled displays (Win32 physical coordinates are converted for Qt).
* **App icon**: MatraKi.exe now embeds a multi-size icon (16–256 px) and version info; Start menu/desktop shortcuts, taskbar, tray and the installer use it.
* **HTTPS update checks**: OpenSSL 1.1.1w DLLs (libssl-1_1-x64, libcrypto-1_1-x64) are bundled; the build fails if they are missing.
* **Faster & more stable**: ~120 MB of JSON is no longer parsed at start-up, menus stop repainting in a loop, no crash on exit from the input engine's popup, the logo menu toggle is wired once, Light/Dark switches re-colour the layout menu.

## [1.3.0] - 2026-12-28 — Native Voice Typing for Windows / উইন্ডোজে নেটিভ ভয়েস টাইপিং

### বাংলা
* **ভয়েস টাইপিং এখন সত্যিই কাজ করে (Windows)**: আর Python বা ffmpeg লাগবে না। মাইক্রোফোন সরাসরি Qt Multimedia দিয়ে ধরা হয়, কথা থামলেই সেই অংশ লেখায় রূপান্তর হয় — বাংলা (bn-BD) ও ইংরেজি (en-US)। সব কাজ ব্যাকগ্রাউন্ডে, উইন্ডো কখনো আটকে যায় না; লেখা বলার ক্রমেই যুক্ত হয়।
* **যেকোনো অ্যাপে অটো-পেস্ট**: যে অ্যাপে লিখছিলেন (Word, Chrome, Notepad...) মাত্রা-কী সেটি মনে রাখে এবং Ctrl+V দিয়ে সেখানেই লেখা বসিয়ে দেয়।
* **গ্লোবাল শর্টকাট Ctrl+Shift+Space**: যেকোনো অ্যাপ থেকে ভয়েস টাইপিং চালু/বন্ধ করুন — ফোকাস না সরিয়েই।
* **পরিষ্কার বাংলা ত্রুটি বার্তা**: মাইক্রোফোন নেই, ইন্টারনেট নেই বা Windows Privacy-তে মাইক্রোফোন অনুমতি বন্ধ থাকলে স্পষ্ট বার্তা ও "মাইক্রোফোন সেটিংস" বাটন। শব্দের মাত্রা দেখার লেভেল মিটারও যোগ হয়েছে।
* **সিস্টেম ট্রে আইকন**: টুলবার দেখান/লুকান, বাংলা/English টগল, ভয়েস টাইপিং, সেটিংস, Windows-এর সাথে চালু ও বন্ধ করার অপশন।
* **Windows চালু হলে মাত্রা-কী চালু করুন**: সেটিংস, ট্রে মেনু ও ইনস্টলার থেকে চালু করা যায়।
* **জায়গা মনে রাখে**: টুলবার সরানোর সাথে সাথেই অবস্থান সংরক্ষিত হয়; ভয়েস টাইপিং উইন্ডোর অবস্থান, ভাষা ও অটো-পেস্ট পছন্দও মনে থাকে।
* **আবার চালু করলে**: "already running" বার্তার বদলে চলমান মাত্রা-কী-এর টুলবার সামনে চলে আসে।
* **হাই-DPI ও রেসপন্সিভ**: 125%–200% স্কেলিং-এ ঝকঝকে ইন্টারফেস; ছোট স্ক্রিনে কোনো ডায়ালগ আর স্ক্রিনের বাইরে কাটা পড়ে না।
* **দ্রুততর**: ভারী ডায়ালগ প্রথম ব্যবহারে তৈরি হয় (দ্রুত চালু), হার্পার যাচাই ব্যাকগ্রাউন্ডে চলে, MSVC রিলিজ বিল্ড /O2 + LTCG দিয়ে অপ্টিমাইজড।

### English
* **Voice typing that really works on Windows**: no Python or ffmpeg any more. The microphone is captured natively with Qt Multimedia (any device format is converted to 16 kHz mono), an adaptive voice-activity detector cuts speech into utterances and each one is recognised asynchronously (Bangla bn-BD / English en-US). The UI never blocks and text is appended in the order it was spoken.
* **Auto-paste into the app you were using**: MatraKi tracks the last foreground application and pastes there with Ctrl+V (SendInput), restoring focus when needed. The Linux xdotool path is kept; Linux builds without Qt Multimedia fall back to `arecord`.
* **Global hotkey Ctrl+Shift+Space** starts/stops voice typing from any application without stealing focus (Ctrl+Space still toggles Bangla/English).
* **Clear Bangla error messages** for no microphone, no internet and blocked microphone privacy (with a button that opens Windows Settings → Privacy → Microphone), plus a live input level meter.
* **System tray icon** with show/hide toolbar, Bangla/English toggle, voice typing, settings, start-with-Windows and quit.
* **Start with Windows** option (HKCU Run key) in Settings, the tray menu and as an optional installer task.
* **Remembers positions**: the toolbar position is saved as soon as it is dragged; the voice window remembers its position, language and auto-paste choice.
* **Single instance**: launching MatraKi again brings the running toolbar back instead of an error box.
* **High-DPI & responsive**: exact fractional scaling (PassThrough), high-DPI pixmaps, and every dialog is clamped to the visible screen so nothing clips at 125–200 % scaling or on small screens.
* **Faster**: About/Settings/Layout Viewer are created on first use, Harper checks run asynchronously, the single-instance probe no longer can stall start-up, cheaper global event filters, and MSVC Release builds use /O2 /Gy /Gw + /GL /LTCG with /OPT:REF /OPT:ICF.
* macOS: the app bundle now declares NSMicrophoneUsageDescription for voice typing.

## [1.2.0] - 2026-11-27 — Onyx Design System
* **Complete Interface Redesign**: Every surface of the desktop application now follows a single, hand-drawn "Onyx" design language — the floating toolbar, the logo menu, the layout picker, the settings page, the About page, the "About current layout" dialog, the layout viewer, the auto-correct dictionary and the Harper grammar dialog.
* **Vector Icon Set**: All icons are now drawn as resolution independent vector art (`MatraKiIcons`) instead of raster PNGs, so they stay crisp on every display and always follow the active theme colour.
* **Brand Mark**: A new vector brand mark (`MatraKiLogo`) — the rounded brass tile with the ivory keycap and the Bengali "ম" and the signature red status dot — is used in the toolbar, in every dialog header and on the official website.
* **Onyx Menus**: The logo menu and the layout picker were rebuilt with custom rows that support a leading icon, a trailing caption ("Live keyboard") and an inline switch for the Harper grammar engine.
* **Real Switch Controls**: All on/off options in the settings page now use pill switches instead of ON/OFF text buttons, and the page is grouped into onyx cards with a scrollable body.
* **About Layout Dialog**: Rebuilt to show the layout name and version chip, engine statistics (trained words / auto-correct entries), maintainer and description in a single, clean card.
* **Shared Update Checker**: The GitHub / updates.json check was extracted into `MatraKiUpdater` and is now available from both the logo menu and the settings page. It detects the way MatraKi was installed and downloads the correct asset.
* **One-Click In-App Updates**: The update dialog now downloads the new release itself, shows live progress, installs it and restarts MatraKi — no browser hop required. AppImages replace themselves, portable/user-local installs receive the new binary and missing AI data files, and system `.deb`/`.rpm` installs use `pkexec` once. Release notes are de-Markdowned and an offline/failed check gets a clear retry state.
* **Release Feed**: The release workflow now publishes direct `.deb` / `.rpm` / `.AppImage` asset URLs in `updates.json` (and the root `UPDATES.json`) for every release, so the fallback path can update too.
* **Adaptive Theme**: Light and Dark modes were re-tuned to the new palette, with a redesigned rounded, translucent window frame for every dialog.
* **Frameless Dialog Chrome**: Dialogs now hide the native title bar so the Onyx surface runs edge to edge; each header carries its own close button and the top strip doubles as a drag handle.
* **Keycap Artwork**: The layout charts and the application icon were regenerated in the same ivory/brass keycap style, with dark and light variants.
* **Website Re-skin**: The official download centre and live studio now use the same Onyx palette as the application.
* **Developer Preview**: `MATRAKI_UI_SHOTS=/some/dir ./matraki-gui` renders every window of the interface to PNG for quick visual review.

## [1.1.0] - 2026-11-15 (Adaptive Theme & Harper AI Edition)
* **Complete UI Redesign & Tech Aesthetic**: Full redesign across TopBar, SettingsDialog, AboutDialog, LayoutViewer, AutoCorrectDialog, and contextual menus with a modern, professional, minimalist classic tech theme.
* **Adaptive Dark & Light Modes**: Added automatic computer OS theme detection (supporting FreeDesktop Portal, GNOME, Deepin, KDE, and Qt palettes) alongside manual options (`Auto (System Detect)`, `Dark Tech Mode`, `Light Classic Mode`) with instant live theme switching and contrast-adapted dual icons.
* **Integrated Harper Grammar Checker**: Added real-time English and Bengali grammar verification engine with subject-verb concordance rules.
* **Expanded Vocabulary**: Deep-learning trained dictionary expanded to 38,000+ words with zero-latency lookups.
* **Instant Productivity Templates**: Added fast shortcodes for job applications (`!applybn`, `!applyen`), CV / resumes (`!cvbn`, `!cven`), and formal emails (`!emailbn`, `!emailen`).
* **Live In-Keyboard Calculator & Unit Converters**: Real-time math evaluation with `=` and 16 unit / currency conversions.
* **Pure Linux Dedicated Packaging**: Fully streamlined packaging for `.deb` (Ubuntu, Debian, Deepin, Mint), `.AppImage`, `.rpm` (Fedora, openSUSE), and portable tarballs (`.tar.gz`).
* **Comprehensive Modern Screenshot Showcase**: Added full visual suite to official portal with high-DPI desktop, settings, templates, grammar, and layout viewer previews.

## [1.0.0] - 2026-11-09
* First public release of MatraKi Keyboard AI Smart Edition.

* Complete re-implementation of input method functionalities in Rust. ([#107][107]) It is [~1.2x faster in searching][3] dictionary suggestions.
* Dictionary suggestion is now available in Fixed Method Layouts(Provat, National etc.) ([#61][61], [#6][6])
* Phonetic suggestion now includes the typed English word as the last item in the suggestion list. ([#121][121], [#124][124])
* UI Refresh & Polish
    * Uses Material Design Icons. ([#165][165])
    * Merges the About button and it's menu into the Icon button which is also used to move the TopBar. This shrinks the TopBar a little. ([#165][165])
    * Redesign the Layout Viewer Dialog. ([#115][115], [#145][145])
    * Redesign the About Dialog. ([#116][116], [#155][155])
    * Redesign the Settings Dialog. This also merges all the available settings from the settings menu. ([#159][159])
    * Polish the Auto Correct entries Dialog. ([#164][164])
* Introduces a new Fixed Keyboard layout format. ([#143][143])
    * Now all of the keyboard layout we distribute are 58% smaller altogether.
    * Properly supports [other system keyboard layouts][36] instead of just the Qwerty layout.
    * Supports AltGr & ShiftAltGr layer of numerical keys.
    * Automatic conversion of old layout formats.
* Now AltGr layer can be typed with the Right Alt key in Fixed Keyboard methods. ([#152][152])
* **Bug Fix**: Handle the BackSlash key in Fixed Keyboard methods. ([#98][98])
* **Bug Fix**: Crash when using the Arrow keys in phonetic method. ([#123][123])
* **Bug Fix**: Fix writing of `Hasant` + `য` and য-ফলা(`্য`) in Fixed Keyboard methods. ([#117][117], [#163][163])
* **Bug Fix**: Fix Window Manager losing the track of the TopBar issue. ([#153][153], [#171][171])
* Follows XDG Directory Specification for storing user specific data. ([#16][16]) Automatically [migrates user specific files][143] into the new place.
* Changes binary names to be more UNIX like. ([#103][103])
* Huge infrastructural change: We now use Github Actions and Bintray for automating our testing and package deployment. ([#130][130])

[107]: https://github.com/MatraKi/MatraKi-Keyboard/pull/107
[3]: https://github.com/MatraKi/riti/pull/3
[61]: https://github.com/MatraKi/MatraKi-Keyboard/issues/61
[6]: https://github.com/MatraKi/riti/pull/6
[121]: https://github.com/MatraKi/MatraKi-Keyboard/issues/121
[124]: https://github.com/MatraKi/MatraKi-Keyboard/pull/124
[16]: https://github.com/MatraKi/MatraKi-Keyboard/issues/16
[165]: https://github.com/MatraKi/MatraKi-Keyboard/pull/165
[116]: https://github.com/MatraKi/MatraKi-Keyboard/issues/116
[155]: https://github.com/MatraKi/MatraKi-Keyboard/pull/155
[159]: https://github.com/MatraKi/MatraKi-Keyboard/pull/159
[164]: https://github.com/MatraKi/MatraKi-Keyboard/pull/164
[115]: https://github.com/MatraKi/MatraKi-Keyboard/issues/115
[145]: https://github.com/MatraKi/MatraKi-Keyboard/pull/145
[143]: https://github.com/MatraKi/MatraKi-Keyboard/pull/143
[36]: https://github.com/MatraKi/MatraKi-Keyboard/issues/36
[98]: https://github.com/MatraKi/MatraKi-Keyboard/issues/98
[123]: https://github.com/MatraKi/MatraKi-Keyboard/issues/123
[152]: https://github.com/MatraKi/MatraKi-Keyboard/issues/152
[117]: https://github.com/MatraKi/MatraKi-Keyboard/issues/117
[163]: https://github.com/MatraKi/MatraKi-Keyboard/issues/163#issuecomment-689956532
[103]: https://github.com/MatraKi/MatraKi-Keyboard/pull/103
[153]: https://github.com/MatraKi/MatraKi-Keyboard/issues/153
[171]: https://github.com/MatraKi/MatraKi-Keyboard/pull/171
[130]: https://github.com/MatraKi/MatraKi-Keyboard/pull/130
## 1.5.1
* Fixes a dictionary loading issue which was affecting in some scenarios. ([#73](https://github.com/MatraKi/MatraKi-Keyboard/issues/73))
* Polished some UI dialogs. ([#66](https://github.com/MatraKi/MatraKi-Keyboard/pull/66))
## 1.5.0
* AutoCorrect item is shown as the first suggestion item if available when writing using Avro Phonetic method. ([#42](https://github.com/MatraKi/MatraKi-Keyboard/pull/42))
* Performance update for Avro Phonetic suggestion making code. ([#42](https://github.com/MatraKi/MatraKi-Keyboard/pull/42))
* Be less restrictive when saving users selection. ([#41](https://github.com/MatraKi/MatraKi-Keyboard/pull/41)) 
* Now it is possible to write using AltGr and ShiftAltGr layer when using Fixed layout methods. Fixes bug [#40](https://github.com/MatraKi/MatraKi-Keyboard/issues/40).
* Auto-update checking is now configurable from settings dialog. There is now also a menu item in the TopBar for instant update checking. ([#32](https://github.com/MatraKi/MatraKi-Keyboard/issues/32))
* Fixed a crash. ([#52](https://github.com/MatraKi/MatraKi-Keyboard/issues/52))
## 1.4.0
* Fixes a serious bug [#26](https://github.com/MatraKi/MatraKi-Keyboard/issues/26).
* MatraKi will check for updates automatically and notify the user if an update is available.
## 1.3.0
* MatraKi now features a Phonetic AutoCorrect Preference Dialog [#20](https://github.com/MatraKi/MatraKi-Keyboard/pull/20). User now can view/edit/add AutoCorrect entries.
* Better Topbar integration with X11 windowing system and reduce the size of TopBar [#22](https://github.com/MatraKi/MatraKi-Keyboard/pull/22).
* Let users turn off candidate box [#11](https://github.com/MatraKi/MatraKi-Keyboard/issues/11)
* Build system improvement. There is no need to pass `CMAKE_INSTALL_PREFIX` when building.
* Now supports RPM packaging.
* Fixed issue [#17](https://github.com/MatraKi/MatraKi-Keyboard/issues/17). MatraKi was failing to store Layout setting when using Qt 5.10 version.
* Improved Settings dialog UI.
* Rewritten Avro Layout conversion code. MatraKi now handles errors more gracefully and reports them to the user.

## 1.2.0
* Fixed a memory leak.
* Fixed a long standing bug [#8](https://github.com/MatraKi/MatraKi-Keyboard/issues/8).
## 1.1.0
* Improve Phonetic support. Resolves issue [#2](https://github.com/MatraKi/MatraKi-Keyboard/issues/2). Now Phonetic support is mostly complete!
* A new button in TopBar for easily moving it.
* User can select candidate by clicking.
* These new layouts were added: **Munir Optima (uni)**, **Avro Easy**, **National (Jatiya)** and **Probhat**. Thanks to [OmicronLab](https://www.omicronlab.com/) because these layouts were also imported from [Avro Keyboard](https://www.omicronlab.com/avro-keyboard.html)!

## 1.0.0
First release! All things are new!

**Changes after 0.1.0 beta:**
* New feature: Tab to switch between the matches in candidate window
* While typing numbers in phonetic method, pressing : should make it : not ঃ
* Old Reph feature in fixed typing method
* User can select the orientation of candidate window in Settings
* Icons for MatraKi by [@saaiful](https://github.com/saaiful)

**Known issues:**
* [Implement suffix phonetic suggestion](https://github.com/MatraKi/MatraKi-Keyboard/issues/2)

## 0.1.0
Beta release
