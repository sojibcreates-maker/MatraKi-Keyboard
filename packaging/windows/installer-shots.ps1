# MatraKi Keyboard — capture every page of the Windows installer (1.6.0).
# Runs setup.exe interactively on the runner desktop, grabs the wizard
# window with PrintWindow on each page (welcome, options, installing,
# finished) and steps on with Enter (the default button).
# Usage: installer-shots.ps1 -Setup <setup.exe> -Out <dir> -Tag <name>
param([string]$Setup, [string]$Out, [string]$Tag = "100")
$ErrorActionPreference = "Stop"
New-Item -ItemType Directory -Force -Path $Out | Out-Null
Add-Type -AssemblyName System.Drawing
Add-Type -AssemblyName System.Windows.Forms
if (-not ("MkShot" -as [type])) {
Add-Type -ReferencedAssemblies System.Drawing -TypeDefinition @"
using System;
using System.Drawing;
using System.Drawing.Imaging;
using System.Runtime.InteropServices;
public static class MkShot {
  [DllImport("user32.dll")] public static extern bool SetProcessDPIAware();
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h, out RECT r);
  [DllImport("user32.dll")] public static extern bool PrintWindow(IntPtr h, IntPtr hdc, uint flags);
  [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
  [DllImport("user32.dll")] public static extern bool IsWindowVisible(IntPtr h);
  [DllImport("user32.dll")] public static extern uint GetDpiForWindow(IntPtr h);
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left, Top, Right, Bottom; }
  public static string Grab(IntPtr h, string file) {
    RECT r; GetWindowRect(h, out r);
    int w = r.Right - r.Left, ht = r.Bottom - r.Top;
    if (w <= 0 || ht <= 0) return "empty";
    using (var bmp = new Bitmap(w, ht, PixelFormat.Format32bppArgb)) {
      using (var g = Graphics.FromImage(bmp)) {
        IntPtr dc = g.GetHdc();
        PrintWindow(h, dc, 2);
        g.ReleaseHdc(dc);
      }
      bmp.Save(file, ImageFormat.Png);
    }
    return w + "x" + ht + " dpi " + GetDpiForWindow(h);
  }
}
"@
}
[void][MkShot]::SetProcessDPIAware()

function Find-Wizard($proc) {
  for ($i = 0; $i -lt 120; $i++) {
    Start-Sleep -Milliseconds 250
    # the setup .exe starts a second (temporary .tmp) process that owns the wizard
    $cands = Get-Process | Where-Object { $_.MainWindowTitle -like "MatraKi Keyboard*Setup*" -and $_.MainWindowHandle -ne 0 }
    if ($cands) { return $cands[0] }
  }
  throw "installer window not found"
}

function Press-Enter($h) {
  [void][MkShot]::SetForegroundWindow($h)
  Start-Sleep -Milliseconds 300
  [System.Windows.Forms.SendKeys]::SendWait("{ENTER}")
}

$p = Start-Process -FilePath $Setup -PassThru
$w = Find-Wizard $p
$h = $w.MainWindowHandle
Start-Sleep -Milliseconds 1200
Write-Host "welcome: " ([MkShot]::Grab($h, "$Out/installer-1-welcome-$Tag.png"))
Press-Enter $h
Start-Sleep -Milliseconds 1200
Write-Host "options: " ([MkShot]::Grab($h, "$Out/installer-2-options-$Tag.png"))
Press-Enter $h
# installing: frames until the page changes
for ($i = 0; $i -lt 30; $i++) {
  Start-Sleep -Milliseconds 120
  try { [void][MkShot]::Grab($h, "$Out/installing-frame-$Tag-$i.png") } catch { break }
}
Start-Sleep -Seconds 4
$w = Find-Wizard $p
$h = $w.MainWindowHandle
Write-Host "finished: " ([MkShot]::Grab($h, "$Out/installer-4-finished-$Tag.png"))
# uncheck "launch now" is not needed: MatraKi is closed right after
Press-Enter $h
Start-Sleep -Seconds 3
Get-Process -Name MatraKi -ErrorAction SilentlyContinue | Stop-Process -Force
Write-Host "done $Tag"
