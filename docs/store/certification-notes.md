# Notes for certification (paste into Partner Center → Submission options)

MatraKi Keyboard is a free, open-source (GPL-3.0) Bangla (Bengali) input tool
for Windows. Source: https://github.com/sojibcreates-maker/MatraKi-Keyboard

How to test
1. Start MatraKi. A small toolbar appears (and a tray icon). A welcome guide
   lists the shortcuts.
2. Open Notepad, press Ctrl+Space (Bangla mode) and type `ami bhalo achi`
   then Space → "আমি ভালো আছি". Press Ctrl+Space again for English.
3. Copy a few texts, press Ctrl+Alt+V → clipboard history; Enter pastes.
4. Ctrl+Alt+E → emoji & Bangla symbols; click one to insert it.
5. Select `kemon acho` in Notepad and press Ctrl+Alt+P → "কেমন আছো".
6. Voice typing (optional, needs a microphone and internet): click the mic
   button on the toolbar, accept the one-time consent, speak.
No account or sign-in is needed.

Restricted capability `runFullTrust` — justification
MatraKi is a desktop input method. To type Bangla into any application it
must (a) observe key presses system-wide with a low-level keyboard hook
(WH_KEYBOARD_LL) while Bangla mode is on, (b) insert the composed Bangla text
into the focused application with SendInput (KEYEVENTF_UNICODE), (c) register
global shortcuts (RegisterHotKey), and (d) read the caret position of the
foreground window (GetGUIThreadInfo / accessibility caret) to place its
suggestion popup. None of this is possible inside an AppContainer. Key
presses are never logged, stored or transmitted; in English mode they are
passed through untouched (only Ctrl+Space is watched).

Microphone
Used only for voice typing, after an in-app consent prompt. Audio is sent over
HTTPS to Google's speech recognition service only while the microphone is on.

Updates / startup
The packaged build has no self-updater (updates come from the Store). Start
with Windows uses the package StartupTask, disabled by default and enabled
only when the user turns it on.
