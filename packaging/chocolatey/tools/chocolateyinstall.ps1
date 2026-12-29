$ErrorActionPreference = 'Stop'

# Official installer from the MatraKi Keyboard GitHub release (Inno Setup, x64).
$packageArgs = @{
  packageName    = $env:ChocolateyPackageName
  fileType       = 'exe'
  url64bit       = 'https://github.com/sojibcreates-maker/MatraKi-Keyboard/releases/download/v1.5.0/MatraKi-Keyboard-1.5.0-windows-setup.exe'
  checksum64     = '20DE3CE98B18C5D212EE8D3D43B8369326972A209A9D7E58822E0516525203A0'
  checksumType64 = 'sha256'
  softwareName   = 'MatraKi Keyboard*'
  silentArgs     = '/VERYSILENT /SUPPRESSMSGBOXES /NORESTART /SP-'
  validExitCodes = @(0)
}

Install-ChocolateyPackage @packageArgs
