# MatraKi v3.11 (versionCode 24), 2026-12-03

## v3.11
- **Voice accuracy**
  - Bangla (in-keyboard Google `SpeechRecognizer`): asks for 5 alternatives (`EXTRA_MAX_RESULTS 5`) with `EXTRA_CONFIDENCE_SCORES`; the keyboard re-scores them with the Bangla dictionary (share of known words, word frequency, bigram links) plus the recognizer's confidence and keeps the first result unless another is clearly better (`VoiceRank`). Longer end-of-speech silence (setting + 0.8 s, ≤ 7 s), Android 13+ `EXTRA_ENABLE_FORMATTING` (quality) and `EXTRA_BIASING_STRINGS` with the user's most-typed words. `bn-BD` falls back once to `bn-IN` on ERROR_LANGUAGE_NOT_SUPPORTED / UNAVAILABLE. Live partial text kept. The RecognizerIntent fallback also asks for 5 results and passes them to the cleanup.
  - AI cleanup (Groq `openai/gpt-oss-120b` → `openai/gpt-oss-20b`) now receives CONTEXT (the last ~200 chars before the cursor), USER WORDS (learned vocabulary) and the recognizer's ALTERNATIVES, with a tighter prompt: keep every word except fillers/stutters/the replaced part of a clear self-correction, fix obvious mis-recognitions, user-word spelling, । ? , punctuation (Bangla questions end with ?), Bangla digits in Bangla text, «মানে» that explains is kept, never translate or add. Results that echo the context or copy a label are rejected. Bangla digits are also enforced locally (`VoiceText.bnDigits`, not inside Latin words) when «বাংলা অঙ্ক» is on. Tested with 11 noisy Bangla/English transcripts (work/voice_cleanup_v311.md).
  - Whisper (English): temperature 0, `language`, `prompt` = the user's words + the text before the cursor; `whisper-large-v3` for clips ≤ 30 s, falling back to `whisper-large-v3-turbo` if the key can't use it (both verified on the built-in key 2026-12-03).
- **Faster, lighter dictionary** (`Dictionary.kt`): the asset is parsed in one pass without `split()`, primitive arrays and a boxing-free merge sort replace the 150k-entry HashMap and boxed sorts, binary-search membership, LRU caches of the top candidates per prefix / typo / phonetic key, compact sorted bigrams (24 per word), words of the active layout load first and bigrams after both word lists, emoji categories warmed on the same background thread. JVM benchmark (`DictBenchTest`, v3.10 class kept as `LegacyWordDict`): Bangla load 401–464 ms → 229–329 ms (words usable after 171–261 ms), English 123–162 ms → 80–84 ms (usable after ~50 ms), English completion ~0.9–1.4 ms → ~1–9 µs cached, English typo lookup 9.7–16.4 ms → 2.5 ms, Bangla phonetic lookup ≈ same uncached, ~1–2 µs cached.
- **English keyboard**: proximity-weighted autocorrect (QWERTY neighbours 0.45, doubled key 0.45, missing double letter 0.45, swap 0.6, missing apostrophe 0.3) + word frequency with a character-set pre-filter; contractions (dont → don't, im → I'm, doesnt, youre, theyre… ambiguous ones like cant/wont/lets only as suggestions), i → I, ALL-CAPS words corrected in caps, mixed-case words (iPhone) left alone; ⌫ right after an autocorrect restores the typed word and learns it so it isn't corrected again. Auto-capitalisation, double-space → ". " and the autocorrect/auto-cap toggles kept.
- **More word suggestions**: one ranker (`Suggest`) merges prefix completions, typo-tolerant matches, next-word predictions for the previous word and learned words (up to 8 + typed/auto-pick); the suggestion bar reuses its chips, gives the first three the full width and scrolls the rest. Learned word pairs (`user_bn_bg.txt` / `user_en_bg.txt`, ≤ 4000) rank predictions; included in backup/restore and «শেখা শব্দ মুছে ফেলুন». Phonetic picks use the previous word to break ties. Long-press a suggestion: a learned word is removed from the learned list («শেখা শব্দ থেকে মুছে ফেলা হলো»), others are hidden; the strip refreshes without it.
- **Emoji panel**: Unicode emoji 14.0 categories (Recent, Smileys & Emotion, People & Body, Animals & Nature, Food & Drink, Travel & Places, Activities, Objects, Symbols, Flags, plus the Bangladesh picks) in one canvas grid with Bangla section headers (L(bn,en)), an icon tab bar that jumps to each section and follows the scroll, touched-cell highlight, skin tone applied, only visible rows drawn, emoji the phone's font can't draw are hidden (`Paint.hasGlyph`). New asset `emoji_cats.txt` (13 KB), new line icons (clock, leaf, plane, ball, bulb, hash, flag). Search (emoji_kw) and the phrase/kaomoji tabs kept.
- **Probhat**: key map checked against xkeyboard-config `ben_probhat`; long-press adds the AltGr/number-row letters (ৗ ঌ ৠ ৄ ঽ ঞ ৎ) and common juktakkhor (ক্ষ ক্ত ক্র স্ত ন্ত ন্দ জ্ঞ …); typing rules (`ProbhatCompose`): a kar at the start of a word, after হসন্ত or after a vowel/kar becomes its full vowel, ে+া → ো, ে+ৗ → ৌ, double হসন্ত ignored; Bangla completions, typo matches (ি/ী, ু/ূ, ন/ণ, স/শ/ষ … cost less) and next-word predictions through the ranker.
- **Smoother drawing**: key gradients cached per key (no `LinearGradient`/`RectF` allocations in `onDraw`), popup/gloss rects reused, the incognito space label cached, `Phonetic.distance` without per-call arrays.
- Tests: `TypingEngineTest` (11: proximity, autocorrect, contractions, ranker, learning, phonetic/next, N-best rescoring, parse/sort, Probhat sequences, Probhat suggestions, voice text) and `DictBenchTest` pass, with `WhisperTest` and `UpdateFeedTest`. Permissions unchanged: VIBRATE, INTERNET, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED, POST_NOTIFICATIONS, RECORD_AUDIO.

## v3.10
- **Hybrid voice: Google for Bangla, Whisper for English.** Whisper's Bangla was inaccurate; the phone's own recognizer (Google) is much better. New `PhoneVoice.kt` runs `SpeechRecognizer.createSpeechRecognizer` directly inside the keyboard's VoicePanel (no full-screen dialog): live partial text under the mic, brass level meter from `onRmsChanged`, «চালু হচ্ছে…» → «শুনছি…», ✓ = stopListening, ✕ = cancel. Intent: free-form, EXTRA_LANGUAGE/PREFERENCE `bn-BD` (en-US for English), partial results on, EXTRA_PREFER_OFFLINE false, calling package, complete/possibly-complete silence = the auto-stop setting (1.5–6 s, 3 s when it is 0), minimum length 4 s. Uses the existing RECORD_AUDIO grant (MicPermissionActivity, text now covers both engines).
  - Fallbacks: recognizer not available, creation/startListening throws, no callback within 5 s, or a service error with nothing heard → the v3.7 RecognizerIntent `VoiceActivity`. NO_MATCH/SPEECH_TIMEOUT keep the last partial text or toast «কিছু শোনা যায়নি»; INSUFFICIENT_PERMISSIONS opens the permission page.
  - Then, with «AI ক্লিনআপ» on and a key available, the final text goes to the Groq chat cleanup (`openai/gpt-oss-120b` → `openai/gpt-oss-20b`), panel shows «লিখছি…» / «AI ক্লিনআপ দাঁড়ি-কমা ঠিক করছে»; on any error the offline VoiceClean (or the raw text). The VoiceActivity fallback also runs the AI cleanup (it stays invisible up to 6 s, then uses the offline tidy-up).
  - Cleanup prompt tightened: adds । ? and commas to unpunctuated recognizer text, «মানে» between two alternatives is a self-correction, fixes only obvious spelling of common words, never changes names/brands/unknown words or the speaker's dialect.
- **Settings › ভয়েস**: engine = «স্মার্ট (বাংলায় Google, ইংরেজিতে Whisper)» (new default) / «শুধু ফোনের ভয়েস» / «শুধু Whisper», one per row. Everyone is moved to Smart once on upgrade (pref flag `voice_v310`), including v3.8/v3.9 explicit choices; later choices stick. Own-key card unchanged. «Whisper-এর ভাষা» → «ভয়েসের ভাষা»; «বাংলা» routes Smart to Google, «English» to Whisper, «লেআউট অনুযায়ী»/«অটো» follow the layout. Whisper still falls back to the phone's voice (now in-panel) on 401/429/network. New IME/panel strings are L(bn,en).
- Manifest: `<queries>` adds `android.speech.RecognitionService` (Android 11+ package visibility so SpeechRecognizer can bind Google). Permissions unchanged: VIBRATE, INTERNET, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED, POST_NOTIFICATIONS, RECORD_AUDIO.

## v3.9
- **Built-in Whisper AI voice, no setup**: the app now ships with a Groq key, so Whisper AI (Groq) is the default voice engine for everyone and the mic works right away (a stored explicit «ফোনের ভয়েস» choice from v3.8 is kept).
  - Key injection: `app/build.gradle.kts` task `genBuiltInKey` (runs before `preBuild`) reads the gitignored `secrets/groq.key` in the project root and writes `build/generated/source/builtinkey/main/com/sojib/matraki/BuiltInKey.kt` with the key XOR-masked by a fresh SecureRandom mask on every build (two byte arrays, no string constant); `BuiltInKey.value` decodes it lazily in memory. Without the file the key is empty and voice uses the phone's recognizer, so the public repo still builds. R8 minify + resource shrinking were already on. Checked: the plain key, its UTF-16 and reversed forms are in no file of the APK; the only `gsk_` in classes.dex is the field hint «gsk_…».
  - Settings › ভয়েস: engine order «Whisper AI · ফোনের ভয়েস»; card «নিজের কী (ঐচ্ছিক)» directly on the page (masked field, console.groq.com/keys link, «টেস্ট» tests whichever key is active, «বিল্ট-ইন কী ব্যবহার করুন» clears the user's key). The user's key overrides the built-in one. Setup-friction text and the «key needed» toast removed.
  - Fallback to the phone's voice on 401/403, 429 and network errors (the user says it again): 429 → toast «Whisper ব্যস্ত, ফোনের ভয়েস চালু হলো» and Whisper pauses 60 s; a rejected key pauses it 10 min.
- **Shared-quota protection**: recordings are limited to 60 s by default (new slider «একবারে সর্বোচ্চ রেকর্ডিং», 15–120 s; was 5 min); silent recordings (no voice level detected) are never uploaded; clips over 30 s use `whisper-large-v3-turbo`, shorter ones `whisper-large-v3` unless «দ্রুত মোড».
- Cleanup fallback model is now `openai/gpt-oss-20b` (`llama-3.3-70b-versatile` returns 404 model_not_found on the built-in key). Real call verified from the sandbox on 2026-12-02: whisper-large-v3 (bn) 200, gpt-oss-120b 200, gpt-oss-20b 200.
- WhisperTest: `sttModelChoice`. Permissions unchanged: VIBRATE, INTERNET, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED, POST_NOTIFICATIONS, RECORD_AUDIO.

## v3.8 (versionCode 21)
- **Whisper AI voice typing (Wispr-Flow style)**: new Settings › ভয়েস page. «ভয়েস ইঞ্জিন»: ফোনের ভয়েস (the v3.7 RecognizerIntent bridge, unchanged and the default without a key) or Whisper AI (Groq).
  - The user's own Groq API key: masked field, stored only in local prefs and left out of backup files (skipped on export and on restore); «কী পাবেন: console.groq.com/keys» link; «টেস্ট» calls `GET https://api.groq.com/openai/v1/models`; «মুছুন».
  - Language: লেআউট অনুযায়ী (default: Bangla on Bangla layouts, English on English) / অটো / বাংলা / English.
  - Models (checked on console.groq.com/docs on 2026-12-02): `whisper-large-v3` (most accurate, best for Bangla); «দ্রুত মোড» switches to `whisper-large-v3-turbo`.
  - «AI ক্লিনআপ» (default on): Groq chat completions with `openai/gpt-oss-120b` (reasoning_effort low; falls back to `llama-3.3-70b-versatile` if the key can't use it) and a strict prompt: same language and script, fillers out (উম, আ, মানে, um, uh), self-corrections applied («৬টায়, না না ৭টায়» → «৭টায়»), । for Bangla, never translate or add. The answer is rejected (raw transcript kept) if it changes script, grows or shrinks too much, or the call fails.
- **Recording UI inside the keyboard** (replaces the keys, Onyx/brass): pulsing mic with a live level ring and rolling level meter, timer, «শুনছি…», ✓ stop/send, ✕ cancel; auto-stop after 2 s of silence once speech was heard (0–6 s in settings, 0 = only ✓), stops if nothing is heard in 8 s, 5-minute maximum. AudioRecord 16 kHz mono PCM16 → WAV in cacheDir, deleted after the upload. Then «লিখছি…» and a multipart POST to `/openai/v1/audio/transcriptions` (model, language unless auto, response_format json, temperature 0, prompt = the recent words before the cursor). Network work runs off the main thread; Bangla toasts for no internet, a bad key (401/403), the 429 rate limit and other errors. If the user moved to another field meanwhile, the text goes to the clipboard instead. Blocked in incognito and password fields; hiding the keyboard drops a recording in progress.
- **Microphone permission**: RECORD_AUDIO added. An IME can't request it, so the mic opens a transparent page with a Bangla explanation and the system prompt (or the app's permission settings after «don't ask again»), then the user taps the mic again. No other new permissions.
- «কিবোর্ড খুললে শুরু হবে» now lists every layout: শেষটা, ফনেটিক, English, প্রভাত, ইউনিজয়, বর্ণমালা, জাতীয়, বিজয়, ইনস্ক্রিপ্ট, অভ্র ইজি, হাতে লেখা (fixes the v3.7 TODO).
- Permissions: VIBRATE, INTERNET, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED, POST_NOTIFICATIONS, RECORD_AUDIO.

## v3.7
- New Bangla layouts, each with shift layers and long-press extras, enabled in Settings › লেআউট and listed in the long-press-space picker:
  - **জাতীয় (National / Jatiya)**, the Bangladesh Computer Council standard. Key map from OpenBangla Keyboard `data/National_Jatiya.json` (imported from Avro Keyboard); AltGr letters (ৠ ঌ ৢ ঽ ৰ ৱ ॥ ৺) are on long-press. A kar at the start of a word becomes its vowel.
  - **বিজয় (Bijoy classic)**: the same key positions as Unijoy, but Bijoy's typing order: ি ে ৈ are typed before the consonant and placed after the whole cluster (ে ক ্ ষ → ক্ষে, ে ক া → কো), র্ (⇧ ৃ) is typed after the consonant (ম র্ → র্ম), হসন্ত + কার → স্বরবর্ণ (g f → আ).
  - **ইনস্ক্রিপ্ট (InScript Bengali)**, the Indian standard. Key map from xkeyboard-config `symbols/in` (ben_inscript); ড/ঢ/য + ় compose to ড় ঢ় য়.
  - **অভ্র ইজি (Avro Easy)**. Key map from OpenBangla Keyboard `data/Avro_Easy.json`; a kar at the start of a word becomes its vowel.
- **হাতে লেখা (Handwriting)** layout: a dark Onyx pad with brass ink and the hint «এখানে লিখুন»; recognition starts 600 ms after the last stroke; candidates show in the suggestion bar (the top one is typed as the composing word); row with ?১২৩, layout switch, বাং/EN toggle, space, clear, delete (stroke undo first, repeats on hold) and enter. Recognition uses the online Google Input Tools handwriting endpoint (bn-t-i0-handwrit / en-t-i0-handwrit); only strokes are sent; blocked in incognito and password fields.
- **Voice typing**: new mic button in the toolbar (emoji, clipboard, mic, translate, one-hand, settings). It opens a transparent activity that calls the phone's speech recognizer (RecognizerIntent, bn-BD in Bangla layouts, en-US in English) and commits the text when the field has focus again. No RECORD_AUDIO permission. No recognizer → Bangla toast. Off in incognito and password fields.
- **ভয়েস ক্লিনআপ** setting (default on): drops fillers (উম, আ, মানে মানে; um, uh), stutters (the the), capitalizes English sentences and I, ends Bangla sentences with । and English with .
- Permissions unchanged: VIBRATE, INTERNET, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED, POST_NOTIFICATIONS.

## v3.6.1
- Play Protect fix: v3.6 showed «Harmful app blocked» on some phones, most likely because a sideloaded keyboard could download and install APKs. Removed REQUEST_INSTALL_PACKAGES, the in-app APK download and verification, the APK content provider and the «allow unknown apps» flow.
- Updates now open a download link: the 12-hour background check (JobScheduler, persisted) and the manual check on the আপডেট page stay; a newer version shows the notification «মাত্রা-কী X এসেছে — ডাউনলোড করতে ট্যাপ করুন», and tapping it opens the APK URL from `update.json` in the browser. The user installs it.
- Updates page: version, notes and a «ডাউনলোড করুন» button that opens the same link. The auto download (Wi-Fi) switch is gone; «অটো আপডেট চেক» and «নোটিফিকেশন» stay.
- Permissions: VIBRATE, INTERNET, ACCESS_NETWORK_STATE, RECEIVE_BOOT_COMPLETED, POST_NOTIFICATIONS.

## v3.6
- Automatic updates: the app reads `android/update.json` from GitHub (jsDelivr fallback) every ~12 hours (JobScheduler, survives reboot) and when the settings app opens (throttled to 3 h).
- New version found: downloads in the background on Wi-Fi (auto download, default on), verifies size, SHA-256, package, versionCode and signing certificate, then notifies «ইনস্টলের জন্য তৈরি»; one tap opens the system installer.
- New Settings › আপডেট / Updates page: current version, «আপডেট চেক করুন» with live status (checking / up to date / new version with notes / downloading x% / install), toggles for auto check, auto download (Wi-Fi) and notifications. About page links to it and shows the real version.
- First install asks once for «Install unknown apps» with a Bangla explanation; POST_NOTIFICATIONS asked on Android 13+.
- Note: v3.5 and older have no updater; install v3.6 manually once.

## v3.5
- Enter key shows an icon that matches the field's action (send, search, go, next, done, new line) on a brass gradient key.
- Shift key: active state on a brass gradient with a caps-lock icon; inactive Shift and Delete use modern gradient keys with Lucide icons.
- Clipboard: pin, unpin, close and clear-all are now small rounded icon chips.

## v3.4
- The MatraKi logo on the keyboard is no longer clickable.
- Language key redesigned: full brass gradient with gloss, globe icon and layout name on one line.

## v3.3
- Cleaner toolbar: only emoji, clipboard, translate, one-hand and settings. Incognito moved to Settings › Privacy.

## v3.2
- MatraKi logo at the left of the suggestion bar (can be turned off in settings).

# MatraKi v3.1 (versionCode 13)

## Translate (user report: «Translate option কাজ করে না»)
- New real translation: toolbar 文A (lc_languages) opens TranslatePanel (Translate.kt). Source = selected text, else the current line before the cursor (max 1200 chars).
- Auto direction (Bangla text → English, else → বাংলা) with ⇄ swap chip; result buttons «বসান» (replaces the source), «কপি», «বন্ধ»; loading text; Bangla errors (ইন্টারনেট নেই, সময় শেষ, অনেক বেশি অনুরোধ, সার্ভার কোড); tap the error to retry.
- Google gtx endpoint on a background thread (HttpURLConnection, 8 s timeouts, org.json), result posted to the main thread; stale results ignored.
- Off in incognito and in password/number fields (toast). Setting «অনুবাদ (ইন্টারনেট লাগে)» (prefs.translateOn, default on) explains only the translated text goes to Google. INTERNET permission added.
- Banglish → বাংলা convert kept as its own toolbar tool with a new wand icon (lc_wand).

## Bugs fixed
- Number/phone/date fields used the symbols layer with Bangla digits (apps reject them) → new number pad with ASCII digits (phone variant with + * #).
- Number/phone/date fields allowed smart tools (=, @…), learning and stats → now restricted like password fields (OTP chip still works in number fields).
- Fields with NO_SUGGESTIONS flag were learned from → no learning there.
- Emoji search stayed active after switching fields or opening a panel (typing went into the search) → reset on field start / panel open.
- Composing word was dropped on field change / keyboard hide → finished (kept as shown) in onFinishInputView / onFinishInput.
- Edit panel «সিলেক্ট» mode stayed on after leaving the panel or field → reset; the button now shows its on/off state.
- Incognito leaks: emoji recents, emoji frequency (incl. emoji search pick), typing stats and suggestion counts were still saved → all skipped in incognito / restricted fields.
- Toolbar incognito/fancy state went stale when changed from the app settings → refreshed on every field start.
- Photo theme decoded kb_bg.jpg at full size → sampled to screen width (OOM risk).
- Clipboard listener: getItemAt(0) on an empty clip, history saved even with history off, huge clips → guarded; size cap 20 000 chars.
- Dictionary: learning/forgetting a word while the word list was still loading could break loading (concurrent change) → ignored until ready.
- Emoji-frequency cache in the keyboard was stale after restore/reset in the app and could overwrite restored data → cache re-reads when the stored value changes.
- Settings text used the keyboard theme's text color (custom/colored themes made the app unreadable, e.g. dark text on Onyx) → app ink/muted always Onyx/Paper colors.
- Backup file contained clipboard history and OTP codes → excluded (new prefs are included automatically).
- Settings loaded its own Tiro typeface every open → uses the shared cached font (Ui.bnFont); removed unused static typeface in the IME.
- Long-press on space/🌐/⏎/?123 gave no haptic → now does.

## New features (offline)
- Long-press space: suggestion bar lists the enabled layouts (✓ current) plus «⌨ অন্য কিবোর্ড».
- Swipe up on a key types its corner number/symbol (setting under Glide & gestures, prefs.swipeUp). Works alongside glide typing (short straight swipe only).
- Edit panel tools: «Aa কেস» (lower → Title → UPPER) and «১২৩ ⇄ 123» for the selection (stays selected), «শব্দ গণনা» (selection or whole field), one-tap «তারিখ» / «সময়», and ⌫.
- Clipboard auto-expire: never / 1 hour / 1 day / 7 days (pinned items stay), prefs.clipExpireH.
- Shortcut (!snippet) editing: tap to edit (key and text), Delete button in the dialog, long-press delete now asks first.
- Updated tips/guide and quick help for translate, wand convert, layout picker, swipe-up, edit panel, number pad.
