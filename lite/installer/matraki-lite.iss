; MatraKi Keyboard Lite — installer for Windows 7 SP1 / 8 / 8.1 (Inno Setup 6.3+)
; Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
;
; ISCC /DAppVer=1.0.0 /DArch=x64|x86 /DStageDir=... /DOutDir=... /DRepoDir=... matraki-lite.iss
;
; Own AppId and folder: installs next to the full MatraKi Keyboard without
; touching it (the full version's uninstall key is "MatraKi Keyboard_is1").

#ifndef AppVer
  #define AppVer "1.0.0"
#endif
#ifndef Arch
  #define Arch "x64"
#endif

[Setup]
AppId={{6B0C1F52-3A7E-4C59-9C1D-4D2A7E8B5F11}
AppName=MatraKi Keyboard Lite
AppVersion={#AppVer}
AppVerName=MatraKi Keyboard Lite {#AppVer} ({#Arch})
AppPublisher=Md Sojib Hossain
AppPublisherURL=https://sojibcreates-maker.github.io/MatraKi-Keyboard/
AppSupportURL=https://github.com/sojibcreates-maker/MatraKi-Keyboard/issues
AppUpdatesURL=https://sojibcreates-maker.github.io/MatraKi-Keyboard/
VersionInfoVersion={#AppVer}
VersionInfoProductName=MatraKi Keyboard Lite
VersionInfoCompany=Md Sojib Hossain
VersionInfoDescription=MatraKi Keyboard Lite setup (Windows 7/8)
SetupIconFile={#RepoDir}\src\frontend\matraki.ico
UninstallDisplayIcon={app}\MatraKiLite.exe
UninstallDisplayName=MatraKi Keyboard Lite
DefaultDirName={autopf}\MatraKi Lite
DefaultGroupName=MatraKi Lite
DisableProgramGroupPage=yes
DisableDirPage=auto
PrivilegesRequired=lowest
PrivilegesRequiredOverridesAllowed=dialog
; Windows 7 with Service Pack 1 is the oldest system Qt 5.15 runs on.
MinVersion=6.1sp1
#if Arch == "x64"
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
#endif
CloseApplications=yes
RestartApplications=no
Compression=lzma2/ultra64
SolidCompression=yes
LZMAUseSeparateProcess=yes
WizardStyle=modern
OutputDir={#OutDir}
OutputBaseFilename=MatraKi-Keyboard-Lite-{#AppVer}-win7-{#Arch}-setup
LicenseFile={#RepoDir}\LICENSE

[Languages]
Name: "en"; MessagesFile: "compiler:Default.isl"

[Messages]
WelcomeLabel2=This will install [name/ver] on your computer.%n%nমাত্রা-কী লাইট: Windows 7 / 8 / 8.1-এর জন্য ছোট ও দ্রুত বাংলা কীবোর্ড — যেকোনো অ্যাপে বাংলা লিখুন (ফোনেটিক, প্রভাত, জাতীয়, বিজয়, ইউনিজয়)।%n%nWindows 10/11? Use the full MatraKi Keyboard instead.

[Tasks]
Name: "autostart"; Description: "Start with Windows (উইন্ডোজ চালু হলে চালু হবে)"
Name: "desktopicon"; Description: "{cm:CreateDesktopIcon}"; Flags: unchecked

[Files]
Source: "{#StageDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs

[Icons]
Name: "{group}\MatraKi Lite"; Filename: "{app}\MatraKiLite.exe"
Name: "{group}\Uninstall MatraKi Lite"; Filename: "{uninstallexe}"
Name: "{autodesktop}\MatraKi Lite"; Filename: "{app}\MatraKiLite.exe"; Tasks: desktopicon

[Registry]
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueType: string; ValueName: "MatraKi Lite"; \
  ValueData: """{app}\MatraKiLite.exe"" --autostart"; Tasks: autostart; Flags: uninsdeletevalue
Root: HKCU; Subkey: "Software\Microsoft\Windows\CurrentVersion\Run"; ValueName: "MatraKi Lite"; \
  Flags: dontcreatekey uninsdeletevalue

[Run]
Filename: "{app}\MatraKiLite.exe"; Description: "{cm:LaunchProgram,MatraKi Lite}"; Flags: nowait postinstall skipifsilent

[UninstallRun]
Filename: "{sys}\taskkill.exe"; Parameters: "/F /IM MatraKiLite.exe"; Flags: runhidden; RunOnceId: "KillLite"

[Code]
function InitializeSetup(): Boolean;
var
  V: TWindowsVersion;
begin
  Result := True;
  GetWindowsVersionEx(V);
  if (V.Major >= 10) and not WizardSilent() then
    MsgBox('MatraKi Keyboard Lite is made for Windows 7 / 8 / 8.1.' + #13#10 +
           'On Windows 10/11 the full MatraKi Keyboard has more features (voice typing, on-screen keyboard, themes).' + #13#10#13#10 +
           'Setup will continue.', mbInformation, MB_OK);
end;
