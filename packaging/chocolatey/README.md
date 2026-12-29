# Chocolatey package: matraki-keyboard

Source for the Chocolatey community package of MatraKi Keyboard
(https://community.chocolatey.org/packages/matraki-keyboard once published).

- `matraki-keyboard.nuspec` — package metadata
- `tools/chocolateyinstall.ps1` — downloads the official Inno Setup installer from the GitHub release, verifies its SHA-256, installs silently
- `tools/chocolateyuninstall.ps1` — finds "MatraKi Keyboard*" in the uninstall registry and runs Inno's `unins000.exe /VERYSILENT`

The installer is downloaded from the project's own official release URL at install time,
so no binary is embedded and no VERIFICATION.txt is needed.

## New version

1. Update `<version>` and `<releaseNotes>` (and the `@vX.Y.Z` in `<iconUrl>`) in the nuspec.
2. Update `url64bit` and `checksum64` (SHA-256 of the new `MatraKi-Keyboard-X.Y.Z-windows-setup.exe`) in `tools/chocolateyinstall.ps1`.
3. `choco pack` then `choco push matraki-keyboard.X.Y.Z.nupkg -s https://push.chocolatey.org/ -k <API key>`

Or run the **Chocolatey publish** workflow (`.github/workflows/chocolatey-publish.yml`); it does steps 1–3
automatically and only pushes when the `CHOCO_API_KEY` repository secret is set.
