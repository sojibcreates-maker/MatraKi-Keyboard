$ErrorActionPreference = 'Stop'

$packageName  = $env:ChocolateyPackageName
$softwareName = 'MatraKi Keyboard*'

# MatraKi lives in the tray; close it so the uninstaller can remove its files.
Get-Process -Name 'MatraKi' -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue

[array]$keys = Get-UninstallRegistryKey -SoftwareName $softwareName

if ($keys.Count -eq 1) {
  $keys | ForEach-Object {
    # Inno Setup: UninstallString = "C:\Program Files\MatraKi-Keyboard\unins000.exe"
    $file = "$($_.UninstallString)".Trim('"')
    if (-not $file) {
      $file = Join-Path "$($_.InstallLocation)".Trim('"') 'unins000.exe'
    }

    $packageArgs = @{
      packageName    = $packageName
      fileType       = 'exe'
      silentArgs     = '/VERYSILENT /SUPPRESSMSGBOXES /NORESTART'
      validExitCodes = @(0)
      file           = $file
    }

    Uninstall-ChocolateyPackage @packageArgs
  }
} elseif ($keys.Count -eq 0) {
  Write-Warning "$packageName has already been uninstalled by other means."
} elseif ($keys.Count -gt 1) {
  Write-Warning "$($keys.Count) matches found!"
  Write-Warning "To prevent accidental data loss, no programs will be uninstalled."
  Write-Warning "Please alert the package maintainer that the following keys were matched:"
  $keys | ForEach-Object { Write-Warning "- $($_.DisplayName)" }
}
