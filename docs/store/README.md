# Microsoft Store submission kit — MatraKi Keyboard (Windows)

| File | What it is |
|---|---|
| `listing.md` | Store listing text in English and Bangla (name, short + long description, features, search terms, “what's new”, additional info) |
| `privacy-policy.md` | Privacy policy text (the published page is `docs/privacy-windows.html`) |
| `certification-notes.md` | Notes for the certification testers + `runFullTrust` justification + policy checklist |
| `screenshots/` | 8 screenshots, 1920 × 1080 PNG, the real widgets of MatraKi 1.5.1 rendered on Windows (`MATRAKI_STORE_SHOTS=dir QT_SCALE_FACTOR=1.5 MatraKi.exe`, run by `.github/workflows/windows-screenshots.yml`) |

Privacy policy URL for Partner Center:
**https://sojibcreates-maker.github.io/MatraKi-Keyboard/privacy-windows.html**

## Package

The Windows CI job (`.github/workflows/build-win-mac.yml`) builds
`MatraKi-Keyboard-<ver>-store.msix` from the same deployed folder as the
installer (manifest template `packaging/msix/Package.appxmanifest.in`,
assets `packaging/msix/Assets`, regenerate with
`python3 tools/generate_msix_assets.py`). It is **unsigned on purpose**:
Partner Center accepts it and the Store re-signs every MSIX with a
Microsoft certificate. A second copy, `*-sideload-test.msix`, is signed with
a throw-away self-signed certificate (`*-sideload-test.cer`) for trying the
packaged build on your own PC (install the .cer into *Local Machine →
Trusted People* first, then double-click the .msix).

## Before the first upload

1. Partner Center → **Apps and games → New product → MSIX or PWA app** →
   reserve the name `MatraKi Keyboard - মাত্রা-কী বাংলা কীবোর্ড` (or the
   name you get).
2. Open the app → **Product management → Product identity** and copy:
   - `Package/Identity/Name` → repository variable **MSIX_IDENTITY_NAME**
   - `Package/Identity/Publisher` (`CN=…`) → **MSIX_PUBLISHER**
   - `Package/Properties/PublisherDisplayName` → **MSIX_PUBLISHER_DISPLAY_NAME**
   - the reserved name → **MSIX_DISPLAY_NAME**
   (GitHub → Settings → Secrets and variables → Actions → *Variables*.)
3. Re-run **Build & Publish Windows + macOS** with `release_tag` = the
   release (or pass the four values as workflow inputs). Upload the new
   `*-store.msix` on the submission's **Packages** page.
4. Store listings: paste `listing.md`, upload `screenshots/`, set the
   privacy URL above. Properties: category *Productivity*. Age rating:
   complete the IARC questionnaire. Pricing: Free.
5. **Submission options → Notes for certification**: paste
   `certification-notes.md` (the `runFullTrust` justification is required).

The placeholder values (`MdSojibHossain.MatraKiKeyboard`,
`CN=MatraKi-Placeholder`) only work for local testing; an upload with them
is rejected because they do not match your reservation.
