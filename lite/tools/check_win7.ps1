# MatraKi Keyboard Lite — static Windows 7 compatibility check of a staged
# folder (needs dumpbin from the MSVC environment).
#
#   check_win7.ps1 -Stage <folder> [-Report <file>]
#
# Fails when
#   * a DLL is needed that is neither in the folder nor part of Windows 7 SP1,
#   * any module imports a function that only exists on Windows 8 or newer
#     (DPI, pointer, WaitOnAddress, GetSystemTimePreciseAsFileTime, ...),
#   * an executable asks for an OS / subsystem version above 6.1.
param(
  [Parameter(Mandatory = $true)][string]$Stage,
  [string]$Report = ""
)
$ErrorActionPreference = "Stop"

# DLLs that ship with Windows 7 SP1 (both x86 and x64).
$win7 = @(
  "kernel32.dll","user32.dll","gdi32.dll","advapi32.dll","shell32.dll","ole32.dll","oleaut32.dll",
  "comdlg32.dll","comctl32.dll","ws2_32.dll","ntdll.dll","userenv.dll","bcrypt.dll","oleacc.dll",
  "winmm.dll","imm32.dll","version.dll","netapi32.dll","mpr.dll","uxtheme.dll","dwmapi.dll",
  "crypt32.dll","winspool.drv","shlwapi.dll","secur32.dll","rpcrt4.dll","setupapi.dll","wtsapi32.dll",
  "iphlpapi.dll","dnsapi.dll","opengl32.dll","d3d9.dll","glu32.dll","msimg32.dll","psapi.dll",
  "cfgmgr32.dll","powrprof.dll","wininet.dll","normaliz.dll","usp10.dll","msvcrt.dll","dbghelp.dll",
  "propsys.dll","d3d11.dll","dxgi.dll","d3d10.dll","d3d10_1.dll","d2d1.dll","dwrite.dll","wldap32.dll","authz.dll","credui.dll","mswsock.dll","hid.dll","winhttp.dll","sspicli.dll"
)
# Functions that Windows 7 does not have.
$newer = @(
  "GetSystemTimePreciseAsFileTime","WaitOnAddress","WakeByAddressSingle","WakeByAddressAll","CreateFile2",
  "GetCurrentThreadStackLimits","SetThreadDescription","GetThreadDescription","GetCurrentPackageId",
  "GetCurrentPackageFullName","GetPackageFamilyName","PrefetchVirtualMemory","CopyFile2","GetFirmwareType",
  "GetProcessMitigationPolicy","SetProcessMitigationPolicy","GetDpiForWindow","GetDpiForSystem",
  "SetProcessDpiAwarenessContext","SetThreadDpiAwarenessContext","GetThreadDpiAwarenessContext",
  "GetWindowDpiAwarenessContext","AreDpiAwarenessContextsEqual","EnableNonClientDpiScaling",
  "GetSystemMetricsForDpi","AdjustWindowRectExForDpi","SystemParametersInfoForDpi","GetDpiForMonitor",
  "SetProcessDpiAwareness","GetProcessDpiAwareness","GetPointerType","GetPointerInfo","GetPointerFrameInfo",
  "GetPointerDeviceRects","GetPointerPenInfo","GetPointerTouchInfo","RegisterPointerInputTarget",
  "SkipPointerFrameMessages","InitializeTouchInjection","InjectTouchInput","GetDisplayAutoRotationPreferences",
  "SetDisplayAutoRotationPreferences","IsImmersiveProcess","RoInitialize","RoGetActivationFactory",
  "WindowsCreateString","DiscardVirtualMemory","OfferVirtualMemory","ReclaimVirtualMemory"
)
# Win 8+ only modules (loading any of them statically breaks Windows 7).
$newerDlls = @("shcore.dll","combase.dll","api-ms-win-core-synch-l1-2-0.dll","api-ms-win-core-winrt-l1-1-0.dll",
  "api-ms-win-core-winrt-string-l1-1-0.dll","api-ms-win-shcore-scaling-l1-1-1.dll","api-ms-win-core-path-l1-1-0.dll")

$files = Get-ChildItem -Path $Stage -Recurse -Include *.exe,*.dll
$local = @{}
foreach ($f in $files) { $local[$f.Name.ToLower()] = $true }
$problems = New-Object System.Collections.Generic.List[string]
$lines = New-Object System.Collections.Generic.List[string]

foreach ($f in $files) {
  $imp = & dumpbin /nologo /imports $f.FullName
  $hdr = & dumpbin /nologo /headers $f.FullName
  $dll = $null
  $deps = @()
  foreach ($l in $imp) {
    if ($l -match '^\s{4}(\S+\.(dll|drv))\s*$') { $dll = $Matches[1].ToLower(); $deps += $dll; continue }
    if ($dll -and $l -match '^\s+[0-9A-Fa-f]+\s+(\S+)\s*$') {
      $fn = $Matches[1]
      if ($newer -contains $fn) { $problems.Add("$($f.Name): imports $fn from $dll (Windows 8+ only)") }
    }
  }
  foreach ($d in ($deps | Sort-Object -Unique)) {
    # App-local first: the UCRT redistributable ships its own api-ms-win-*
    # forwarders for Windows 7 (that is what they are for).
    if ($local.ContainsKey($d)) { continue }
    if ($newerDlls -contains $d) { $problems.Add("$($f.Name): needs $d (not on Windows 7)"); continue }
    if ($win7 -contains $d) { continue }
    if ($d -like "api-ms-win-crt-*") { $problems.Add("$($f.Name): needs $d but the UCRT forwarders are not in the folder"); continue }
    if ($d -like "api-ms-win-*" -or $d -like "ext-ms-*") { $problems.Add("$($f.Name): needs API set $d (check it exists on Windows 7)"); continue }
    $problems.Add("$($f.Name): needs $d (not in the folder, not a known Windows 7 DLL)")
  }
  $os = ($hdr | Select-String -Pattern '([0-9]+\.[0-9]+) operating system version').Matches | Select-Object -First 1
  $sub = ($hdr | Select-String -Pattern '([0-9]+\.[0-9]+) subsystem version').Matches | Select-Object -First 1
  $osv = if ($os) { [version]$os.Groups[1].Value } else { [version]"0.0" }
  $subv = if ($sub) { [version]$sub.Groups[1].Value } else { [version]"0.0" }
  if ($f.Extension -eq ".exe" -and ($osv -gt [version]"6.1" -or $subv -gt [version]"6.1")) {
    $problems.Add("$($f.Name): OS version $osv / subsystem $subv is above Windows 7 (6.1)")
  }
  $lines.Add(("{0,-44} os {1,-5} subsys {2,-5} deps: {3}" -f $f.Name, $osv, $subv, (($deps | Sort-Object -Unique) -join ", ")))
}

$out = @("Windows 7 compatibility check of $Stage", "") + $lines + @("")
if ($problems.Count -eq 0) { $out += "RESULT: OK — no Windows 8+ imports, every DLL is in the folder or part of Windows 7" }
else { $out += "RESULT: $($problems.Count) problem(s)"; $out += $problems }
$out | ForEach-Object { Write-Host $_ }
if ($Report) { $out | Set-Content -Path $Report -Encoding UTF8 }
if ($problems.Count -gt 0) { exit 1 }
