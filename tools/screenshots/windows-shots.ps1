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
    using (var bmp = new Bitmap(w, h, PixelFormat.Format32bppArgb)) { using (var g = Graphics.FromImage(bmp)) g.CopyFromScreen(x, y, 0, 0, new Size(w, h)); bmp.Save(file, ImageFormat.Png); }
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
# ---- 1. the app's own render hooks (real Qt on Windows, real fonts) ----
RunHook @{ MATRAKI_UI_SHOTS = "$out\hook\ui" } 240
RunHook @{ MATRAKI_POPUP_SHOT = "$out\hook\popup.png" } 60
RunHook @{ MATRAKI_STORE_SHOTS = "$out\hook\store"; QT_SCALE_FACTOR = "1.5" } 240
# The hooks leave the theme on light and seed sample clipboard items.

# ---- 2. the installed app, live on the desktop ----
$global:n = 0
function Full($name) { $global:n++; [W]::Grab(0, 0, [W]::GetSystemMetrics(0), [W]::GetSystemMetrics(1), ("$out\debug\{0:D2}-{1}.png" -f $global:n, $name)) }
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

Start-Process $exe
Start-Sleep 8
DumpWins "after launch"; Full "launch"
$wins = @(MkWins)
# first-run guide (shows 1.2 s after start)
$big = $wins | Sort-Object { -(($_.R.R - $_.R.L) * ($_.R.B - $_.R.T)) } | Select-Object -First 1
if ($big -and ($big.R.R - $big.R.L) -gt 300) { Snap $big "welcome"; [void][W]::PostMessage($big.H, 0x10, [IntPtr]::Zero, [IntPtr]::Zero); Start-Sleep 1 }
DumpWins "after welcome"; Full "toolbar"
$bar = @(MkWins) | Where-Object { ($_.R.R - $_.R.L) -gt 150 } | Sort-Object { ($_.R.B - $_.R.T) } | Select-Object -First 1
if ($bar) { Snap $bar "toolbar" 18 }

# UI Automation tree of the toolbar (names + rects), for clicking its buttons.
$buttons = @()
try {
  $pidM = (Get-Process MatraKi | Select-Object -First 1).Id
  $cond = New-Object System.Windows.Automation.PropertyCondition ([System.Windows.Automation.AutomationElement]::ProcessIdProperty), $pidM
  $tops = [System.Windows.Automation.AutomationElement]::RootElement.FindAll([System.Windows.Automation.TreeScope]::Children, $cond)
  foreach ($t in $tops) {
    $all = $t.FindAll([System.Windows.Automation.TreeScope]::Descendants, [System.Windows.Automation.Condition]::TrueCondition)
    foreach ($e in $all) { $c = $e.Current; Log ("  uia {0} '{1}' id={2} help='{3}' {4}" -f $c.ControlType.ProgrammaticName, $c.Name, $c.AutomationId, $c.HelpText, $c.BoundingRectangle); if ($c.ControlType -eq [System.Windows.Automation.ControlType]::Button) { $buttons += $e } }
  }
} catch { Log "uia failed: $_" }
function ClickBtn($pattern) {
  foreach ($b in $buttons) { $c = $b.Current; if (($c.Name + ' ' + $c.AutomationId + ' ' + $c.HelpText) -match $pattern) { $r = $c.BoundingRectangle; [W]::Click([int]($r.X + $r.Width / 2), [int]($r.Y + $r.Height / 2), $false); Log "clicked '$($c.Name)' $($c.AutomationId)"; return $true } }
  Log "no button for $pattern"; return $false
}

# Notepad with sample Bangla text next to the toolbar
$np = Start-Process notepad -PassThru; Start-Sleep 3
Set-Clipboard -Value "আমি বাংলায় লিখছি — মাত্রা-কী দিয়ে।"
Start-Sleep 1
Set-Clipboard -Value "আসসালামু আলাইকুম, কেমন আছেন?"
Start-Sleep 1
Set-Clipboard -Value "মিটিং আগামীকাল সকাল ১০টায়।"
Start-Sleep 1
$npw = [W]::Windows() | Where-Object { $_.Pid -eq $np.Id } | Select-Object -First 1
if (-not $npw) { $npw = [W]::Windows() | Where-Object { $_.Title -match 'Notepad' } | Select-Object -First 1 }
if ($npw) { [void][W]::MoveWindow($npw.H, 360, 200, 1200, 640, $true); [void][W]::SetForegroundWindow($npw.H) }
Start-Sleep 1
Set-Clipboard -Value "আমি বাংলায় লিখছি — মাত্রা-কী দিয়ে।`r`nআসসালামু আলাইকুম, কেমন আছেন?`r`nমিটিং আগামীকাল সকাল ১০টায়।"
Chord @(0x11) 0x56; Start-Sleep 1
DumpWins "notepad"; Full "notepad"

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
  Esc; if ($w) { [void][W]::PostMessage($w.H, 0x10, [IntPtr]::Zero, [IntPtr]::Zero) }; Start-Sleep 1
}
# voice hotkey (Ctrl+Shift+Space): consent dialog first time on a fresh PC
$before = @(MkWins); Chord @(0x11, 0x10) 0x20; Start-Sleep 2
$w = NewWin $before; Full "voice"; if ($w) { Snap $w "voice" }; Esc; if ($w) { [void][W]::PostMessage($w.H, 0x10, [IntPtr]::Zero, [IntPtr]::Zero) }

# toolbar buttons through UI Automation: language, settings, about/logo menu
foreach ($b in @(@{ n = "toolbar-en"; p = 'Mode|বাং|EN|language|ভাষা'; dlg = $false }, @{ n = "settings"; p = 'Settings|সেটিংস'; dlg = $true }, @{ n = "logo-menu"; p = 'Icon|Logo|Menu|মেনু|MatraKi'; dlg = $true })) {
  $before = @(MkWins)
  if (ClickBtn $b.p) {
    Start-Sleep 2; Full $b.n
    if ($b.dlg) { $w = NewWin $before; if ($w) { Snap $w $b.n } ; Esc; if ($w) { [void][W]::PostMessage($w.H, 0x10, [IntPtr]::Zero, [IntPtr]::Zero) } }
    else { $bar2 = @(MkWins) | Where-Object { ($_.R.R - $_.R.L) -gt 150 } | Sort-Object { ($_.R.B - $_.R.T) } | Select-Object -First 1; if ($bar2) { Snap $bar2 $b.n 18 }; [void](ClickBtn $b.p) }
    Start-Sleep 1
  }
}
DumpWins "end"; Full "end"
Get-Process MatraKi -ErrorAction SilentlyContinue | Stop-Process -Force
Log "done"
