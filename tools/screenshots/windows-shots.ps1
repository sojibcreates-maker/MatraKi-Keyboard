# Real screenshots of the installed MatraKi Keyboard on a Windows runner.
# Used by .github/workflows/windows-screenshots.yml. Output: $env:SHOTS_OUT
param([string]$Tag = "v1.5.1")
$ErrorActionPreference = "Continue"
$out = $env:SHOTS_OUT; if (-not $out) { $out = "$env:RUNNER_TEMP\shots" }
New-Item -ItemType Directory -Force -Path "$out\live", "$out\debug", "$out\hook\ui", "$out\hook\store" | Out-Null
$log = "$out\log.txt"
function Log($m) { $l = "[{0:HH:mm:ss}] {1}" -f (Get-Date), $m; Write-Host $l; Add-Content -Path $log -Value $l -Encoding utf8 }

Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @"
using System; using System.Collections.Generic; using System.Runtime.InteropServices; using System.Text; using System.Drawing; using System.Drawing.Imaging;
public static class W {
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int L, T, R, B; }
  [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)] public struct DEVMODE {
    [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string dmDeviceName; public short dmSpecVersion, dmDriverVersion, dmSize, dmDriverExtra; public int dmFields;
    public int dmPositionX, dmPositionY, dmDisplayOrientation, dmDisplayFixedOutput; public short dmColor, dmDuplex, dmYResolution, dmTTOption, dmCollate;
    [MarshalAs(UnmanagedType.ByValTStr, SizeConst = 32)] public string dmFormName; public short dmLogPixels; public int dmBitsPerPel, dmPelsWidth, dmPelsHeight, dmDisplayFlags, dmDisplayFrequency;
    public int dmICMMethod, dmICMIntent, dmMediaType, dmDitherType, dmReserved1, dmReserved2, dmPanningWidth, dmPanningHeight; }
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern bool EnumDisplaySettings(string d, int m, ref DEVMODE dm);
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int ChangeDisplaySettings(ref DEVMODE dm, int f);
  [DllImport("user32.dll")] public static extern IntPtr SetProcessDpiAwarenessContext(IntPtr v);
  public delegate bool EnumProc(IntPtr h, IntPtr p);
  [DllImport("user32.dll")] public static extern bool EnumWindows(EnumProc cb, IntPtr p);
  [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] public static extern IntPtr GetDC(IntPtr h);
  [DllImport("user32.dll")] public static extern int ReleaseDC(IntPtr h, IntPtr dc);
  [DllImport("gdi32.dll")] public static extern bool BitBlt(IntPtr d, int x, int y, int w, int h, IntPtr s, int sx, int sy, uint rop);
  [DllImport("user32.dll")] public static extern uint GetWindowThreadProcessId(IntPtr h, out uint pid);
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetWindowText(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern int GetClassName(IntPtr h, StringBuilder s, int n);
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
  [DllImport("dwmapi.dll")] public static extern int DwmGetWindowAttribute(IntPtr h, int a, out RECT r, int s);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h, uint m, IntPtr w, IntPtr l);
  [DllImport("user32.dll")] public static extern void keybd_event(byte vk, byte sc, uint f, UIntPtr x);
  [DllImport("user32.dll")] public static extern bool SetCursorPos(int x, int y);
  [DllImport("user32.dll")] public static extern void mouse_event(uint f, int x, int y, uint d, UIntPtr e);
  [DllImport("user32.dll")] public static extern bool SystemParametersInfo(uint a, uint p, string v, uint f);
  [DllImport("user32.dll")] public static extern int GetSystemMetrics(int i);
  [DllImport("user32.dll")] public static extern bool SetSysColors(int n, int[] e, int[] c);
  [DllImport("user32.dll", CharSet = CharSet.Unicode)] public static extern IntPtr FindWindowEx(IntPtr p, IntPtr a, string c, string t);
  [DllImport("user32.dll")] public static extern IntPtr SendMessage(IntPtr h, uint m, IntPtr w, IntPtr l);
  public static void HideDesktopIcons() { IntPtr pm = FindWindowEx(IntPtr.Zero, IntPtr.Zero, "Progman", null); IntPtr dv = FindWindowEx(pm, IntPtr.Zero, "SHELLDLL_DefView", null);
    if (dv == IntPtr.Zero) { EnumWindows((h, p) => { IntPtr d = FindWindowEx(h, IntPtr.Zero, "SHELLDLL_DefView", null); if (d != IntPtr.Zero) dv = d; return true; }, IntPtr.Zero); }
    if (dv != IntPtr.Zero) SendMessage(dv, 0x111, (IntPtr)0x7402, IntPtr.Zero); }
  [DllImport("user32.dll")] public static extern bool MoveWindow(IntPtr h, int x, int y, int w, int hh, bool r);
  public static string SetRes(int w, int h) {
    DEVMODE dm = new DEVMODE(); dm.dmSize = (short)Marshal.SizeOf(typeof(DEVMODE));
    if (!EnumDisplaySettings(null, -1, ref dm)) return "enum failed";
    string before = dm.dmPelsWidth + "x" + dm.dmPelsHeight;
    dm.dmPelsWidth = w; dm.dmPelsHeight = h; dm.dmFields = 0x80000 | 0x100000;
    int r = ChangeDisplaySettings(ref dm, 1);
    return before + " -> rc " + r;
  }
  public class Win { public IntPtr H; public uint Pid; public string Title, Cls; public RECT R; public override string ToString() { return String.Format("0x{0:X} pid={1} [{2}] '{3}' {4},{5} {6}x{7}", H.ToInt64(), Pid, Cls, Title, R.L, R.T, R.R-R.L, R.B-R.T); } }
  public static List<Win> Windows() {
    var list = new List<Win>();
    EnumWindows((h, p) => { if (!IsWindowVisible(h)) return true; uint pid; GetWindowThreadProcessId(h, out pid);
      var t = new StringBuilder(256); GetWindowText(h, t, 256); var c = new StringBuilder(256); GetClassName(h, c, 256);
      RECT r; if (DwmGetWindowAttribute(h, 9, out r, Marshal.SizeOf(typeof(RECT))) != 0) GetWindowRect(h, out r);
      if (r.R - r.L > 4 && r.B - r.T > 4) list.Add(new Win { H = h, Pid = pid, Title = t.ToString(), Cls = c.ToString(), R = r }); return true; }, IntPtr.Zero);
    return list;
  }
  public static void Grab(int x, int y, int w, int h, string file) {
    // BitBlt with CAPTUREBLT: layered (translucent) windows such as the launch splash are included
    using (var bmp = new Bitmap(w, h, PixelFormat.Format32bppArgb)) {
      using (var g = Graphics.FromImage(bmp)) { IntPtr hd = g.GetHdc(); IntPtr sc = GetDC(IntPtr.Zero); BitBlt(hd, 0, 0, w, h, sc, x, y, 0x40CC0020); ReleaseDC(IntPtr.Zero, sc); g.ReleaseHdc(hd); }
      bmp.Save(file, ImageFormat.Png); }
  }
  public static void Key(byte vk, bool up) { keybd_event(vk, 0, up ? 2u : 0u, UIntPtr.Zero); }
  public static void Click(int x, int y, bool right) { SetCursorPos(x, y); System.Threading.Thread.Sleep(80); mouse_event(right ? 8u : 2u, 0, 0, 0, UIntPtr.Zero); mouse_event(right ? 16u : 4u, 0, 0, 0, UIntPtr.Zero); }
}
"@
[void][W]::SetProcessDpiAwarenessContext([IntPtr](-4))
Add-Type -AssemblyName UIAutomationClient, UIAutomationTypes, System.Windows.Forms

Log ("Display: " + [W]::SetRes(1920, 1080))
Start-Sleep 2
Log ("Screen now {0}x{1}" -f [W]::GetSystemMetrics(0), [W]::GetSystemMetrics(1))
try { Log ("DPI: " + (Get-ItemProperty 'HKCU:\Control Panel\Desktop\WindowMetrics' -Name AppliedDPI -ErrorAction Stop).AppliedDPI) } catch { Log "AppliedDPI not set (100%)" }
# Plain, calm desktop: no wallpaper, soft grey-blue background.
Set-ItemProperty 'HKCU:\Control Panel\Colors' -Name Background -Value '214 223 233'
[void][W]::SystemParametersInfo(0x14, 0, "", 3)
[void][W]::SetSysColors(1, @(1), @(214 + (223 -shl 8) + (233 -shl 16)))
[W]::HideDesktopIcons()
foreach ($w in [W]::Windows()) { if ($w.Title -eq 'System Properties') { [void][W]::PostMessage($w.H, 0x10, [IntPtr]::Zero, [IntPtr]::Zero) } }
Set-ItemProperty 'HKCU:\Control Panel\Desktop' -Name WallPaper -Value ''
# Hide the empty desktop icons and minimise every window that is open.
(New-Object -ComObject Shell.Application).MinimizeAll()
Start-Sleep 1

# ---- install ----
$setup = "$env:RUNNER_TEMP\setup.exe"
$ver = $Tag.TrimStart('v')
Invoke-WebRequest "https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/$Tag/MatraKi-Keyboard-$ver-windows-setup.exe" -OutFile $setup
Log ("setup.exe {0} bytes" -f (Get-Item $setup).Length)
$p = Start-Process $setup -ArgumentList '/VERYSILENT', '/SUPPRESSMSGBOXES', '/NORESTART', '/SP-' -Wait -PassThru
Log "installer exit $($p.ExitCode)"
$exe = @("$env:ProgramFiles\MatraKi-Keyboard\MatraKi.exe", "${env:ProgramFiles(x86)}\MatraKi-Keyboard\MatraKi.exe", "$env:LOCALAPPDATA\Programs\MatraKi-Keyboard\MatraKi.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $exe) { $exe = (Get-ChildItem -Path "$env:ProgramFiles", "${env:ProgramFiles(x86)}", "$env:LOCALAPPDATA\Programs" -Filter MatraKi.exe -Recurse -ErrorAction SilentlyContinue | Select-Object -First 1).FullName }
Log "exe: $exe  version: $((Get-Item $exe).VersionInfo.ProductVersion)"
Get-Process MatraKi -ErrorAction SilentlyContinue | Stop-Process -Force

function RunHook($vars, $secs) {
  $psi = New-Object System.Diagnostics.ProcessStartInfo $exe
  $psi.UseShellExecute = $false
  foreach ($k in $vars.Keys) { $psi.EnvironmentVariables[$k] = $vars[$k] }
  $pp = [System.Diagnostics.Process]::Start($psi)
  if (-not $pp.WaitForExit($secs * 1000)) { Log "hook timeout $($vars.Keys)"; $pp.Kill() } else { Log "hook done $($vars.Keys) exit $($pp.ExitCode)" }
}
# ---- 2. the installed app, live on the desktop ----
$global:n = 0
function Full($name) { Get-Process msedge -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue; Start-Sleep -Milliseconds 300; $global:n++; [W]::Grab(0, 0, [W]::GetSystemMetrics(0), [W]::GetSystemMetrics(1), ("$out\debug\{0:D2}-{1}.png" -f $global:n, $name)) }
function MkWins { $ids = @(Get-Process MatraKi -ErrorAction SilentlyContinue | ForEach-Object { $_.Id }); [W]::Windows() | Where-Object { $ids -contains [int]$_.Pid } }
function DumpWins($tag) { Log "--- windows ($tag)"; foreach ($w in [W]::Windows()) { if ($w.Title -or $w.Cls -like 'Qt*') { Log ("  " + $w) } } }
function Snap($w, $name, $m = 24) {
  $x = [Math]::Max(0, $w.R.L - $m); $y = [Math]::Max(0, $w.R.T - $m)
  $wd = [Math]::Min([W]::GetSystemMetrics(0) - $x, ($w.R.R - $w.R.L) + 2 * $m); $ht = [Math]::Min([W]::GetSystemMetrics(1) - $y, ($w.R.B - $w.R.T) + 2 * $m)
  [W]::Grab($x, $y, $wd, $ht, "$out\live\$name.png"); Log "snap $name $wd x $ht ($w)"
}
function NewWin($before) { $bh = @($before | ForEach-Object { $_.H }); MkWins | Where-Object { $bh -notcontains $_.H } | Sort-Object { -(($_.R.R - $_.R.L) * ($_.R.B - $_.R.T)) } | Select-Object -First 1 }
function Chord([byte[]]$mods, [byte]$key) { foreach ($k in $mods) { [W]::Key($k, $false) }; Start-Sleep -Milliseconds 60; [W]::Key($key, $false); [W]::Key($key, $true); foreach ($k in $mods) { [W]::Key($k, $true) } }
function Esc { [W]::Key(0x1B, $false); [W]::Key(0x1B, $true); Start-Sleep -Milliseconds 700 }

function SnapUnion($ws, $name, $m = 20) {
  $l = ($ws | ForEach-Object { $_.R.L } | Measure-Object -Minimum).Minimum; $t = ($ws | ForEach-Object { $_.R.T } | Measure-Object -Minimum).Minimum
  $r = ($ws | ForEach-Object { $_.R.R } | Measure-Object -Maximum).Maximum; $b = ($ws | ForEach-Object { $_.R.B } | Measure-Object -Maximum).Maximum
  $x = [Math]::Max(0, $l - $m); $y = [Math]::Max(0, $t - $m)
  [W]::Grab($x, $y, [Math]::Min([W]::GetSystemMetrics(0) - $x, $r - $l + 2 * $m), [Math]::Min([W]::GetSystemMetrics(1) - $y, $b - $t + 2 * $m), "$out\live\$name.png"); Log "snap-union $name"
}
function NoEdge { Get-Process msedge, MicrosoftEdgeUpdate -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue }
function CloseW($w) { if ($w -and ($w.R.B - $w.R.T) -gt 120) { [void][W]::PostMessage($w.H, 0x10, [IntPtr]::Zero, [IntPtr]::Zero) } }
function Bar { @(MkWins) | Where-Object { ($_.R.R - $_.R.L) -gt 150 -and ($_.R.B - $_.R.T) -lt 120 } | Sort-Object { $_.R.T } | Select-Object -First 1 }
# x offsets of the toolbar buttons at 100 % (bar 313 px wide): logo, বাং, layout, mic, settings
$BX = @{ logo = 20; lang = 62; layout = 140; mic = 218; settings = 254 }
function ClickBar($k) { $b = Bar; if (-not $b) { Log "no toolbar"; return }; $s = ($b.R.R - $b.R.L) / 313.0; [W]::Click([int]($b.R.L + $BX[$k] * $s), [int](($b.R.T + $b.R.B) / 2), $false); Log "click bar $k" }

NoEdge
$env:MATRAKI_FULL_MOTION = "1"   # Windows Server: "Show animations" is off = the 0.8 s static splash
Start-Process $exe
# 1.6.4: the launch splash, mid-animation (it fades out by itself after ~4.2 s)
Start-Sleep -Milliseconds 2300
$global:n++; [W]::Grab(0, 0, [W]::GetSystemMetrics(0), [W]::GetSystemMetrics(1), ("$out\live\splash.png"))
Start-Sleep 6
DumpWins "after launch"; Full "launch"
$wins = @(MkWins)
$big = $wins | Where-Object { ($_.R.B - $_.R.T) -gt 200 } | Select-Object -First 1
if ($big) { Snap $big "welcome"; CloseW $big; Start-Sleep 1 }
$bar = Bar
if ($bar) { Snap $bar "toolbar" 16 } else { Log "toolbar not found" }

# toolbar: language button → English, then back
ClickBar lang; Start-Sleep 1; $b = Bar; if ($b) { Snap $b "toolbar-en" 16 }; Full "toolbar-en"; ClickBar lang; Start-Sleep 1
# layout picker
$before = @(MkWins); ClickBar layout; Start-Sleep 1.5; $w = NewWin $before; Full "layout-menu"; if ($w) { SnapUnion @((Bar), $w) "layout-menu" }; Esc
# logo menu, then About from it
$before = @(MkWins); ClickBar logo; Start-Sleep 1.5; $menu = NewWin $before; Full "logo-menu"
if ($menu) {
  SnapUnion @((Bar), $menu) "logo-menu"
  $mh = $menu.R.B - $menu.R.T; Log "menu height $mh"
  $before = @(MkWins); [W]::Click([int]($menu.R.L + 90), [int]($menu.R.T + 0.177 * $mh), $false); Start-Sleep 2
  $w = NewWin $before; Full "about"; if ($w) { Snap $w "about"; CloseW $w }; Start-Sleep 1
}
# logo menu → check for updates (1.5.1 is the newest: "up to date" dialog)
$before = @(MkWins); ClickBar logo; Start-Sleep 1.5; $menu = NewWin $before
if ($menu) {
  $mh = $menu.R.B - $menu.R.T
  $before = @(MkWins); [W]::Click([int]($menu.R.L + 90), [int]($menu.R.T + 0.954 * $mh), $false); Start-Sleep 8
  $w = NewWin $before; Full "update"; if ($w) { Snap $w "update"; CloseW $w }; Start-Sleep 1
}
# settings
$before = @(MkWins); ClickBar settings; Start-Sleep 2.5; $w = NewWin $before; Full "settings"; if ($w) { Snap $w "settings"; CloseW $w }; Start-Sleep 1

# Notepad with sample Bangla text next to the toolbar
$np = Start-Process notepad -PassThru; Start-Sleep 3
foreach ($c in @("আমি বাংলায় লিখছি — মাত্রা-কী দিয়ে।", "আসসালামু আলাইকুম, কেমন আছেন?", "মিটিং আগামীকাল সকাল ১০টায়।")) { Set-Clipboard -Value $c; Start-Sleep 1 }
$npw = [W]::Windows() | Where-Object { $_.Cls -eq 'Notepad' } | Select-Object -First 1
if ($npw) { [void][W]::MoveWindow($npw.H, 460, 230, 1000, 560, $true); [void][W]::SetForegroundWindow($npw.H) }
Start-Sleep 1
Set-Clipboard -Value "আমি বাংলায় লিখছি — মাত্রা-কী দিয়ে।`r`nআসসালামু আলাইকুম, কেমন আছেন?`r`nমিটিং আগামীকাল সকাল ১০টায়।`r`n"
Chord @(0x11) 0x56; Start-Sleep 1
DumpWins "notepad"; Full "notepad"
$npw = [W]::Windows() | Where-Object { $_.Cls -eq 'Notepad' } | Select-Object -First 1
if ($npw -and (Bar)) { SnapUnion @((Bar), $npw) "notepad-toolbar" 24 }

$tests = @(
  @{ name = "clipboard-history"; mods = @(0x11, 0x12); key = 0x56 },
  @{ name = "emoji"; mods = @(0x11, 0x12); key = 0x45 },
  @{ name = "shortcuts"; mods = @(0x11, 0x12); key = 0x4B }
)
foreach ($t in $tests) {
  if ($npw) { [void][W]::SetForegroundWindow($npw.H) }; Start-Sleep -Milliseconds 600
  $before = @(MkWins)
  Chord $t.mods $t.key; Start-Sleep 2
  $w = NewWin $before
  Full $t.name
  if ($w) { Snap $w $t.name } else { Log "no new window for $($t.name)" }
  Esc; CloseW $w; Start-Sleep 1
}
# voice hotkey (Ctrl+Shift+Space): consent dialog the first time, then the pill
if ($npw) { [void][W]::SetForegroundWindow($npw.H) }; Start-Sleep -Milliseconds 600
$before = @(MkWins); Chord @(0x11, 0x10) 0x20; Start-Sleep 2
$w = NewWin $before; Full "voice-consent"; if ($w) { Snap $w "voice-consent" }
# accept: Enter on the default button
[W]::Key(0x0D, $false); [W]::Key(0x0D, $true); Start-Sleep 2.5
DumpWins "after consent"; $before2 = @(MkWins) ; Full "voice-after-consent"
$pill = @(MkWins) | Where-Object { ($_.R.R - $_.R.L) -lt 700 -and ($_.R.B - $_.R.T) -lt 200 -and ($_.R.T -gt 150) } | Select-Object -First 1
if ($pill) { Snap $pill "voice-pill" 20 }
if ($npw) { [void][W]::SetForegroundWindow($npw.H) }; Chord @(0x11, 0x10) 0x20; Start-Sleep 2.5
$pill2 = @(MkWins) | Where-Object { ($_.R.R - $_.R.L) -lt 700 -and ($_.R.B - $_.R.T) -lt 200 -and ($_.R.T -gt 150) } | Select-Object -First 1
Full "voice-2"; if ($pill2) { Snap $pill2 "voice-pill-2" 20 }
Chord @(0x11, 0x10) 0x20; Start-Sleep 1; Esc

DumpWins "end"; Full "end"
Get-Process MatraKi -ErrorAction SilentlyContinue | Stop-Process -Force
Start-Sleep 2
# Hooks run after the live part, so the live app starts from a clean first run.
# ---- 1. the app's own render hooks (real Qt on Windows, real fonts) ----
RunHook @{ MATRAKI_UI_SHOTS = "$out\hook\ui" } 240
RunHook @{ MATRAKI_POPUP_SHOT = "$out\hook\popup.png" } 60
RunHook @{ MATRAKI_STORE_SHOTS = "$out\hook\store"; QT_SCALE_FACTOR = "1.5" } 240
# The hooks leave the theme on light and seed sample clipboard items.

Log "done"
