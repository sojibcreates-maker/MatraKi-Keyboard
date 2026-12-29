; MatraKi Keyboard — Windows installer (Inno Setup 6), 1.6.0 design.
; Copyright (C) 2026 Md Sojib Hossain — GPL-3.0-or-later
;
; Light, minimal wizard: a left sidebar (logo, «মাত্রা-কী / MatraKi Keyboard»,
; steps ১ স্বাগতম · ২ অপশন · ৩ ইনস্টল · ৪ শেষ) and four pages: welcome,
; options (folder + switches), installing, finished. Bangla in the bundled
; Tiro Bangla Regular (loaded privately for the setup only), English in
; Segoe UI.
;
; Compatibility rules — do NOT change:
;   * no AppId: the uninstall key stays "MatraKi Keyboard_is1" (upgrades
;     over 1.2–1.5 and the winget manifest rely on it);
;   * /SILENT, /VERYSILENT, /SUPPRESSMSGBOXES, /NORESTART and /relaunch=1
;     (used by the in-app auto-updater) keep working: in silent mode no
;     custom page is shown and the user's earlier choices are kept.
;
; Build (from the workflow):
;   ISCC /DAppVer=1.6.0 /DStageDir=... /DOutDir=... /DArtDir=... /DRepoDir=... /DInstalledMB=123 matraki_setup.iss

#ifndef AppVer
  #define AppVer "0.0.0"
#endif
#ifndef InstalledMB
  #define InstalledMB "120"
#endif

[Setup]
AppName=MatraKi Keyboard
AppVersion={#AppVer}
AppVerName=MatraKi Keyboard {#AppVer}
AppPublisher=Md Sojib Hossain
AppPublisherURL=https://sojibcreates-maker.github.io/MatraKi-Keyboard/
AppSupportURL=https://github.com/sojibcreates-maker/MatraKi-Keyboard/issues
VersionInfoVersion={#AppVer}
VersionInfoProductName=MatraKi Keyboard
VersionInfoCompany=Md Sojib Hossain
SetupIconFile={#RepoDir}\src\frontend\matraki.ico
UninstallDisplayIcon={app}\MatraKi.exe
UninstallDisplayName=MatraKi Keyboard
CloseApplications=yes
CloseApplicationsFilter=*.exe,*.dll
RestartApplications=yes
DefaultDirName={autopf}\MatraKi-Keyboard
DefaultGroupName=MatraKi Keyboard
OutputDir={#OutDir}
OutputBaseFilename=MatraKi-Keyboard-{#AppVer}-windows-setup
Compression=lzma2
SolidCompression=yes
ArchitecturesAllowed=x64compatible
ArchitecturesInstallIn64BitMode=x64compatible
MinVersion=10.0
WizardStyle=modern
DisableWelcomePage=yes
DisableDirPage=yes
DisableProgramGroupPage=yes
DisableReadyPage=yes
DisableFinishedPage=no
ShowLanguageDialog=no

[Messages]
SetupWindowTitle=%1 Setup
ButtonNext=পরবর্তী  →
ButtonBack=←  পেছনে
ButtonCancel=বাতিল
ButtonInstall=ইনস্টল করুন
ButtonFinish=শেষ
ExitSetupTitle=সেটআপ বন্ধ করবেন?
ExitSetupMessage=মাত্রা-কী এখনও ইনস্টল হয়নি। এখন বন্ধ করলে ইনস্টল হবে না।%n%nপরে আবার সেটআপ চালাতে পারবেন। বন্ধ করবেন?
WizardInstalling=ইনস্টল হচ্ছে
InstallingLabel=মাত্রা-কী আপনার কম্পিউটারে বসানো হচ্ছে — একটু অপেক্ষা করুন।
WizardPreparing=প্রস্তুতি
FinishedHeadingLabel=ইনস্টল সম্পূর্ণ!
FinishedLabel=মাত্রা-কী এখন ব্যবহারের জন্য প্রস্তুত।
FinishedLabelNoIcons=মাত্রা-কী এখন ব্যবহারের জন্য প্রস্তুত।
ClickFinish=

[Files]
Source: "{#StageDir}\*"; DestDir: "{app}"; Flags: ignoreversion recursesubdirs createallsubdirs
; setup-only artwork and font (never installed)
Source: "{#RepoDir}\src\frontend\fonts\TiroBangla-Regular.ttf"; Flags: dontcopy
Source: "{#ArtDir}\*.bmp"; Flags: dontcopy

[Icons]
Name: "{group}\MatraKi Keyboard"; Filename: "{app}\MatraKi.exe"; IconFilename: "{app}\MatraKi.exe"; IconIndex: 0
Name: "{autodesktop}\MatraKi Keyboard"; Filename: "{app}\MatraKi.exe"; IconFilename: "{app}\MatraKi.exe"; IconIndex: 0; Check: WantDesktopIcon

[Run]
Filename: "{app}\MatraKi.exe"; Description: "এখনই মাত্রা-কী চালু করুন"; Flags: nowait postinstall skipifsilent
Filename: "{app}\MatraKi.exe"; Flags: nowait runasoriginaluser; Check: ShouldRelaunch

[UninstallDelete]
Type: dirifempty; Name: "{app}"

[Code]
const
  FR_PRIVATE = $10;
  RunKey = 'Software\Microsoft\Windows\CurrentVersion\Run';
  RunValue = 'MatraKi Keyboard';
  QtKey = 'Software\MatraKi\Keyboard';
  ColAccent = $EB6F1F;   { #1F6FEB as BGR }
  ColText = $1F1814;     { #14181F }
  ColSub = $766A5F;      { #5F6A76 }
  ColLine = $EFE8E3;     { #E3E8EF }
  ColBox = $FBF9F8;      { #F8F9FB }
  ColOk = $508C1A;       { #1A8C50 }

function AddFontResourceEx(FileName: String; Flags: Cardinal; Reserved: Cardinal): Integer;
  external 'AddFontResourceExW@gdi32.dll stdcall';
function RemoveFontResourceEx(FileName: String; Flags: Cardinal; Reserved: Cardinal): Integer;
  external 'RemoveFontResourceExW@gdi32.dll stdcall';

var
  BnFont: String;
  ArtPct: Integer;
  SideW, FootH, PageW: Integer;
  FinishHead, FinishSub: TNewStaticText;
  Sidebar: TBitmapImage;
  WelcomePage, OptionsPage: TWizardPage;
  DirBox: TNewEdit;
  SpaceLabel: TNewStaticText;
  ChkDesktop, ChkAutostart, ChkUpdates, ChkOsk: TNewCheckBox;
  InstallTitle: TNewStaticText;
  FinishTick: TBitmapImage;
  FinishHeadY, FinishLabelY, FinishRunY, FinishRunX, FinishRunW: Integer;

{ ------------------------------------------------------------------ }
{  helpers                                                            }
{ ------------------------------------------------------------------ }

function ShouldRelaunch(): Boolean;
begin
  { In-app updater: MatraKi runs this setup with /SILENT ... /relaunch=1 and
    quits; start it again once the files are replaced. }
  Result := WizardSilent() and (ExpandConstant('{param:relaunch|0}') = '1');
end;

function PrevBool(const Name: String; Default: Boolean): Boolean;
var
  D, V: String;
begin
  if Default then D := '1' else D := '0';
  V := GetPreviousData(Name, D);
  Result := V = '1';
end;

function BoolStr(B: Boolean): String;
begin
  if B then Result := '1' else Result := '0';
end;

function WantDesktopIcon(): Boolean;
begin
  if WizardSilent() or (ChkDesktop = nil) then
    Result := PrevBool('DesktopIcon', True)
  else
    Result := ChkDesktop.Checked;
end;

function ArtFile(const Base: String): String;
begin
  Result := ExpandConstant('{tmp}\') + Base + '-' + IntToStr(ArtPct) + '.bmp';
end;

procedure LoadArt(Img: TBitmapImage; const Base: String);
var
  F: String;
begin
  F := ArtFile(Base);
  if FileExists(F) then Img.Bitmap.LoadFromFile(F);
end;

function MakeLabel(Parent: TWinControl; const Text: String; Bangla: Boolean; SizePt: Integer;
  Color: TColor; X, Y, W: Integer): TNewStaticText;
begin
  Result := TNewStaticText.Create(WizardForm);
  Result.Parent := Parent;
  Result.AutoSize := False;
  Result.WordWrap := True;
  Result.Left := X;
  Result.Top := Y;
  Result.Width := W;
  if Bangla then Result.Font.Name := BnFont else Result.Font.Name := 'Segoe UI';
  Result.Font.Size := SizePt;
  Result.Font.Color := Color;
  Result.Caption := Text;
  Result.AutoSize := True;
  { keep the width: AutoSize with WordWrap grows downwards only }
  Result.Width := W;
end;

function MakeCheck(Parent: TWinControl; const Bn, En: String; Checked: Boolean; Y, W: Integer): TNewCheckBox;
var
  Sub: TNewStaticText;
begin
  Result := TNewCheckBox.Create(WizardForm);
  Result.Parent := Parent;
  Result.Left := 0;
  Result.Top := Y;
  Result.Width := W;
  Result.Height := ScaleY(26);
  Result.Font.Name := BnFont;
  Result.Font.Size := 11;
  Result.Font.Color := ColText;
  Result.Caption := Bn;
  Result.Checked := Checked;
  Sub := MakeLabel(Parent, En, False, 8, ColSub, ScaleX(22), Y + ScaleY(26), W - ScaleX(22));
end;

procedure PanelBox(Parent: TWinControl; X, Y, W, H: Integer; var Inner: TPanel);
var
  Border: TPanel;
begin
  Border := TPanel.Create(WizardForm);
  Border.Parent := Parent;
  Border.BevelOuter := bvNone;
  Border.ParentBackground := False;
  Border.Color := ColLine;
  Border.SetBounds(X, Y, W, H);
  Inner := TPanel.Create(WizardForm);
  Inner.Parent := Border;
  Inner.BevelOuter := bvNone;
  Inner.ParentBackground := False;
  Inner.Color := ColBox;
  Inner.SetBounds(1, 1, W - 2, H - 2);
end;

function FreeGB(const Dir: String): String;
var
  FreeB, TotalB: Int64;
  Drive: String;
begin
  Result := '?';
  Drive := ExtractFileDrive(Dir);
  if Drive = '' then Drive := ExtractFileDrive(ExpandConstant('{autopf}'));
  if GetSpaceOnDisk64(Drive + '\', FreeB, TotalB) then
    Result := IntToStr(FreeB div (1024 * 1024 * 1024)) + ' GB';
end;

procedure UpdateSpace(Sender: TObject);
begin
  if SpaceLabel <> nil then
    SpaceLabel.Caption := 'দরকার ~{#InstalledMB} MB  ·  খালি আছে ' + FreeGB(DirBox.Text);
end;

procedure BrowseClick(Sender: TObject);
var
  D: String;
begin
  D := DirBox.Text;
  if BrowseForFolder('মাত্রা-কী কোথায় ইনস্টল হবে?', D, True) then
  begin
    if CompareText(ExtractFileName(RemoveBackslashUnlessRoot(D)), 'MatraKi-Keyboard') <> 0 then
      D := AddBackslash(D) + 'MatraKi-Keyboard';
    DirBox.Text := D;
    UpdateSpace(nil);
  end;
end;

{ ------------------------------------------------------------------ }
{  pages                                                              }
{ ------------------------------------------------------------------ }

procedure BuildWelcome();
var
  S: TNewNotebookPage;
  W, Y, I: Integer;
  T: TNewStaticText;
  Dot: TBitmapImage;
  Box: TPanel;
  Bn, En: array of String;
begin
  WelcomePage := CreateCustomPage(wpWelcome, '', '');
  S := WelcomePage.Surface;
  W := PageW;
  T := MakeLabel(S, 'মাত্রা-কী-তে স্বাগতম', True, 20, ColText, 0, 0, W);
  T := MakeLabel(S, 'বাংলা ও ইংরেজিতে দ্রুত, নির্ভুল লেখার আধুনিক কীবোর্ড', True, 10, ColSub, 0, ScaleY(46), W);
  SetArrayLength(Bn, 4);
  SetArrayLength(En, 4);
  Bn[0] := 'ফনেটিক ও প্রভাত, জাতীয় সহ ৬+ লেআউট';           En[0] := 'Phonetic, Probhat, National…';
  Bn[1] := 'ভয়েস টাইপিং · Ctrl+Shift+Space';                 En[1] := 'Speak, it types at the cursor';
  Bn[2] := 'ক্লিপবোর্ড, ইমোজি, বিজয়-ইউনিকোড রূপান্তর';       En[2] := 'Clipboard, emoji, converter';
  Bn[3] := 'অন-স্ক্রিন কীবোর্ড ও অটো আপডেট';                 En[3] := 'On-screen keyboard, auto-update';
  Y := ScaleY(86);
  for I := 0 to 3 do
  begin
    Dot := TBitmapImage.Create(WizardForm);
    Dot.Parent := S;
    Dot.AutoSize := True;
    LoadArt(Dot, 'dot');
    Dot.Left := 0;
    Dot.Top := Y + ScaleY(8);
    T := MakeLabel(S, Bn[I], True, 11, ColText, ScaleX(20), Y, W - ScaleX(20));
    T := MakeLabel(S, En[I], False, 8, ColSub, ScaleX(20), Y + ScaleY(24), W - ScaleX(20));
    Y := Y + ScaleY(46);
  end;
  PanelBox(S, 0, Y + ScaleY(8), W, ScaleY(78), Box);
  T := MakeLabel(Box, 'সংস্করণ', True, 9, ColSub, ScaleX(14), ScaleY(10), ScaleX(70));
  T := MakeLabel(Box, '{#AppVer}', False, 9, ColText, ScaleX(84), ScaleY(10), ScaleX(150));
  T := MakeLabel(Box, 'আকার', True, 9, ColSub, W div 2, ScaleY(10), ScaleX(60));
  T := MakeLabel(Box, '~{#InstalledMB} MB', False, 9, ColText, W div 2 + ScaleX(64), ScaleY(10), ScaleX(140));
  T := MakeLabel(Box, 'প্রয়োজন', True, 9, ColSub, ScaleX(14), ScaleY(40), ScaleX(70));
  T := MakeLabel(Box, 'Windows 10/11 · 64-bit', False, 9, ColText, ScaleX(84), ScaleY(40), W div 2 - ScaleX(90));
  T := MakeLabel(Box, 'লাইসেন্স', True, 9, ColSub, W div 2, ScaleY(40), ScaleX(60));
  T := MakeLabel(Box, 'GPL-3.0 · বিনামূল্যে', True, 9, ColText, W div 2 + ScaleX(64), ScaleY(38), W div 2 - ScaleX(70));
end;

procedure BuildOptions();
var
  S: TNewNotebookPage;
  W, Y: Integer;
  T: TNewStaticText;
  B: TNewButton;
begin
  OptionsPage := CreateCustomPage(WelcomePage.ID, '', '');
  S := OptionsPage.Surface;
  W := PageW;
  T := MakeLabel(S, 'কোথায় ও কীভাবে ইনস্টল হবে', True, 20, ColText, 0, 0, W);
  T := MakeLabel(S, 'ফোল্ডার', True, 9, ColSub, 0, ScaleY(48), W);
  DirBox := TNewEdit.Create(WizardForm);
  DirBox.Parent := S;
  DirBox.Font.Name := 'Segoe UI';
  DirBox.Font.Size := 10;
  DirBox.SetBounds(0, ScaleY(70), W - ScaleX(118), ScaleY(28));
  DirBox.Text := WizardForm.DirEdit.Text;
  DirBox.OnChange := @UpdateSpace;
  B := TNewButton.Create(WizardForm);
  B.Parent := S;
  B.Font.Name := BnFont;
  B.Font.Size := 10;
  B.Caption := 'বদলান';
  B.SetBounds(W - ScaleX(108), ScaleY(69), ScaleX(108), ScaleY(30));
  B.OnClick := @BrowseClick;
  SpaceLabel := MakeLabel(S, '', True, 9, ColSub, 0, ScaleY(104), W);
  Y := ScaleY(138);
  ChkDesktop := MakeCheck(S, 'ডেস্কটপে শর্টকাট', 'Desktop shortcut', PrevBool('DesktopIcon', True), Y, W);
  Y := Y + ScaleY(50);
  ChkAutostart := MakeCheck(S, 'Windows চালু হলে মাত্রা-কী চালু', 'Start with Windows', PrevBool('Autostart', True), Y, W);
  Y := Y + ScaleY(50);
  ChkUpdates := MakeCheck(S, 'স্বয়ংক্রিয় আপডেট', 'Automatic updates', PrevBool('AutoUpdate', True), Y, W);
  Y := Y + ScaleY(50);
  ChkOsk := MakeCheck(S, 'অন-স্ক্রিন কীবোর্ড চালু রাখুন', 'Show on-screen keyboard', PrevBool('Osk', False), Y, W);
  UpdateSpace(nil);
end;

procedure StyleInstalling();
var
  P: TNewNotebookPage;
  W: Integer;
begin
  P := WizardForm.InstallingPage;
  W := PageW;
  InstallTitle := MakeLabel(P, 'ইনস্টল হচ্ছে…', True, 20, ColText, 0, 0, W);
  WizardForm.StatusLabel.Font.Name := BnFont;
  WizardForm.StatusLabel.Font.Size := 10;
  WizardForm.StatusLabel.Font.Color := ColSub;
  WizardForm.StatusLabel.SetBounds(0, ScaleY(64), W, ScaleY(24));
  WizardForm.FilenameLabel.Font.Color := ColSub;
  WizardForm.FilenameLabel.SetBounds(0, ScaleY(90), W, ScaleY(20));
  WizardForm.ProgressGauge.SetBounds(0, ScaleY(122), W, ScaleY(10));
end;

procedure CenterLabel(L: TNewStaticText; Y, W: Integer);
begin
  L.AutoSize := False;
  L.WordWrap := False;
  L.AutoSize := True;
  L.Top := Y;
  L.Left := (W - L.Width) div 2;
end;

procedure PlaceFinished();
begin
  { Inno's own heading / text labels are replaced by FinishHead / FinishSub
    (the stock heading is taller than it looks and painted over the text). }
  WizardForm.FinishedHeadingLabel.Visible := False;
  WizardForm.FinishedLabel.Visible := False;
  with WizardForm.RunList do
  begin
    Font.Name := BnFont;
    Font.Size := 11;
    Font.Color := ColText;
    SetBounds(FinishRunX, FinishRunY, FinishRunW, ScaleY(30));
  end;
end;

procedure StyleFinished();
var
  P: TNewNotebookPage;
  W, X, CW, Y: Integer;
  T: TNewStaticText;
  Box: TPanel;
  Keys, UseText: array of String;
  I: Integer;
  K: TPanel;
  KL: TNewStaticText;
begin
  P := WizardForm.FinishedPage;
  W := P.Width;
  WizardForm.WizardBitmapImage2.Visible := False;
  FinishTick := TBitmapImage.Create(WizardForm);
  FinishTick.Parent := P;
  FinishTick.AutoSize := True;
  LoadArt(FinishTick, 'tick');
  FinishTick.Left := (W - FinishTick.Width) div 2;
  FinishTick.Top := ScaleY(26);
  Y := FinishTick.Top + FinishTick.Height + ScaleY(10);
  FinishHead := MakeLabel(P, 'ইনস্টল সম্পূর্ণ!', True, 20, ColText, 0, Y, W);
  CenterLabel(FinishHead, Y, W);
  Y := Y + FinishHead.Height + ScaleY(2);
  FinishSub := MakeLabel(P, 'মাত্রা-কী এখন ব্যবহারের জন্য প্রস্তুত।', True, 10, ColSub, 0, Y, W);
  CenterLabel(FinishSub, Y, W);
  Y := Y + FinishSub.Height + ScaleY(16);
  CW := W - ScaleX(120);
  X := (W - CW) div 2;
  PanelBox(P, X, Y, CW, ScaleY(110), Box);
  SetArrayLength(Keys, 3);
  SetArrayLength(UseText, 3);
  Keys[0] := 'Ctrl + Space';        UseText[0] := 'বাংলা / English';
  Keys[1] := 'Ctrl + Shift + Space'; UseText[1] := 'ভয়েস টাইপিং';
  Keys[2] := 'Ctrl + Alt + K';       UseText[2] := 'সব শর্টকাট';
  for I := 0 to 2 do
  begin
    K := TPanel.Create(WizardForm);
    K.Parent := Box;
    K.BevelOuter := bvNone;
    K.ParentBackground := False;
    K.Color := ColLine;
    K.SetBounds(ScaleX(14), ScaleY(10) + I * ScaleY(32), ScaleX(170), ScaleY(26));
    with TPanel.Create(WizardForm) do
    begin
      Parent := K;
      BevelOuter := bvNone;
      ParentBackground := False;
      Color := clWhite;
      SetBounds(1, 1, K.Width - 2, K.Height - 2);
      Font.Name := 'Segoe UI';
      Font.Size := 9;
      Font.Color := ColText;
      Caption := Keys[I];
    end;
    KL := MakeLabel(Box, UseText[I], True, 10, ColText, ScaleX(198), ScaleY(13) + I * ScaleY(32), CW - ScaleX(210));
  end;
  Y := Y + ScaleY(124);
  FinishRunY := Y;
  FinishRunX := X;
  FinishRunW := CW;
  PlaceFinished();
end;

{ ------------------------------------------------------------------ }
{  frame                                                              }
{ ------------------------------------------------------------------ }

procedure InitializeWizard();
var
  F: String;
  Pct, ContentW, ContentH: Integer;
begin
  { Private Tiro Bangla for this setup only (never installed). }
  BnFont := 'Nirmala UI';
  try
    ExtractTemporaryFile('TiroBangla-Regular.ttf');
    F := ExpandConstant('{tmp}\TiroBangla-Regular.ttf');
    if AddFontResourceEx(F, FR_PRIVATE, 0) > 0 then BnFont := 'Tiro Bangla';
  except
  end;
  { Artwork for the nearest scale factor. }
  Pct := ScaleX(100);
  if Pct < 113 then ArtPct := 100
  else if Pct < 138 then ArtPct := 125
  else if Pct < 163 then ArtPct := 150
  else if Pct < 188 then ArtPct := 175
  else ArtPct := 200;
  try
    ExtractTemporaryFile('sidebar1-' + IntToStr(ArtPct) + '.bmp');
    ExtractTemporaryFile('sidebar2-' + IntToStr(ArtPct) + '.bmp');
    ExtractTemporaryFile('sidebar3-' + IntToStr(ArtPct) + '.bmp');
    ExtractTemporaryFile('sidebar4-' + IntToStr(ArtPct) + '.bmp');
    ExtractTemporaryFile('tick-' + IntToStr(ArtPct) + '.bmp');
    ExtractTemporaryFile('dot-' + IntToStr(ArtPct) + '.bmp');
  except
  end;

  { Window: 760 x 500 (at 100 %), white, sidebar on the left, footer with
    the buttons under the content only. }
  SideW := ScaleX(210);
  FootH := ScaleY(62);
  WizardForm.Color := clWhite;
  WizardForm.ClientWidth := ScaleX(760);
  WizardForm.ClientHeight := ScaleY(500);
  WizardForm.Position := poScreenCenter;

  Sidebar := TBitmapImage.Create(WizardForm);
  Sidebar.Parent := WizardForm;
  Sidebar.AutoSize := False;
  Sidebar.Stretch := True;
  Sidebar.BackColor := $FCF7F4;
  Sidebar.SetBounds(0, 0, SideW, WizardForm.ClientHeight);
  LoadArt(Sidebar, 'sidebar1');

  WizardForm.OuterNotebook.SetBounds(SideW, 0, WizardForm.ClientWidth - SideW, WizardForm.ClientHeight - FootH);
  WizardForm.Bevel.SetBounds(SideW, WizardForm.ClientHeight - FootH, WizardForm.ClientWidth - SideW, 2);
  WizardForm.MainPanel.Visible := False;
  WizardForm.Bevel1.Visible := False;
  ContentW := WizardForm.OuterNotebook.Width - ScaleX(64);
  ContentH := WizardForm.OuterNotebook.Height - ScaleY(36);
  { the page that hosts InnerNotebook keeps its old size otherwise and clips it }
  WizardForm.InnerPage.SetBounds(0, 0, WizardForm.OuterNotebook.Width, WizardForm.OuterNotebook.Height);
  WizardForm.FinishedPage.SetBounds(0, 0, WizardForm.OuterNotebook.Width, WizardForm.OuterNotebook.Height);
  WizardForm.InnerNotebook.SetBounds(ScaleX(32), ScaleY(28), ContentW, ContentH);
  { custom page surfaces still report the pre-resize width here }
  PageW := ContentW;

  with WizardForm.NextButton do
  begin
    Font.Name := BnFont;
    Font.Size := 10;
    SetBounds(WizardForm.ClientWidth - ScaleX(22) - ScaleX(128), WizardForm.ClientHeight - FootH + ScaleY(15), ScaleX(128), ScaleY(34));
  end;
  with WizardForm.BackButton do
  begin
    Font.Name := BnFont;
    Font.Size := 10;
    SetBounds(WizardForm.NextButton.Left - ScaleX(12) - ScaleX(118), WizardForm.NextButton.Top, ScaleX(118), ScaleY(34));
  end;
  with WizardForm.CancelButton do
  begin
    Font.Name := BnFont;
    Font.Size := 10;
    SetBounds(SideW + ScaleX(22), WizardForm.NextButton.Top, ScaleX(96), ScaleY(34));
  end;

  BuildWelcome();
  BuildOptions();
  StyleInstalling();
  StyleFinished();
end;

procedure CurPageChanged(CurPageID: Integer);
begin
  if CurPageID = WelcomePage.ID then LoadArt(Sidebar, 'sidebar1')
  else if CurPageID = OptionsPage.ID then LoadArt(Sidebar, 'sidebar2')
  else if (CurPageID = wpPreparing) or (CurPageID = wpInstalling) then LoadArt(Sidebar, 'sidebar3')
  else if CurPageID = wpFinished then
  begin
    LoadArt(Sidebar, 'sidebar4');
    PlaceFinished();
    WizardForm.BackButton.Visible := False;
    WizardForm.CancelButton.Visible := False;
  end;
end;

function NextButtonClick(CurPageID: Integer): Boolean;
begin
  Result := True;
  if (OptionsPage <> nil) and (CurPageID = OptionsPage.ID) then
  begin
    if Trim(DirBox.Text) = '' then
    begin
      MsgBox('একটি ফোল্ডার বেছে নিন।', mbError, MB_OK);
      Result := False;
      exit;
    end;
    WizardForm.DirEdit.Text := Trim(DirBox.Text);
  end;
end;

procedure RegisterPreviousData(PreviousDataKey: Integer);
begin
  if WizardSilent() or (ChkDesktop = nil) then exit;
  SetPreviousData(PreviousDataKey, 'DesktopIcon', BoolStr(ChkDesktop.Checked));
  SetPreviousData(PreviousDataKey, 'Autostart', BoolStr(ChkAutostart.Checked));
  SetPreviousData(PreviousDataKey, 'AutoUpdate', BoolStr(ChkUpdates.Checked));
  SetPreviousData(PreviousDataKey, 'Osk', BoolStr(ChkOsk.Checked));
end;

procedure CurStepChanged(CurStep: TSetupStep);
begin
  if CurStep <> ssPostInstall then exit;
  { A silent update keeps everything as the user set it in MatraKi. }
  if WizardSilent() then exit;
  if ChkAutostart.Checked then
    RegWriteStringValue(HKCU, RunKey, RunValue, '"' + ExpandConstant('{app}\MatraKi.exe') + '" --autostart')
  else
    RegDeleteValue(HKCU, RunKey, RunValue);
  { MatraKi's own settings (QSettings "MatraKi/Keyboard", native format). }
  if ChkUpdates.Checked then RegWriteStringValue(HKCU, QtKey + '\update', 'autoInstall', 'true')
  else RegWriteStringValue(HKCU, QtKey + '\update', 'autoInstall', 'false');
  if ChkOsk.Checked then RegWriteStringValue(HKCU, QtKey + '\ui', 'oskOnStart', 'true')
  else RegWriteStringValue(HKCU, QtKey + '\ui', 'oskOnStart', 'false');
end;

procedure CurUninstallStepChanged(CurUninstallStep: TUninstallStep);
begin
  if CurUninstallStep = usPostUninstall then RegDeleteValue(HKCU, RunKey, RunValue);
end;

procedure DeinitializeSetup();
begin
  if BnFont = 'Tiro Bangla' then
    RemoveFontResourceEx(ExpandConstant('{tmp}\TiroBangla-Regular.ttf'), FR_PRIVATE, 0);
end;
