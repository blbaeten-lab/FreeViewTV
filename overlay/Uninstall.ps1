$ErrorActionPreference = 'Stop'
$identity = [System.Security.Principal.WindowsIdentity]::GetCurrent().User.Value
$mutex = New-Object System.Threading.Mutex($false, "Local\EliteVision-Install-$identity")
$locked = $false
try {
  try { $locked = $mutex.WaitOne(0) } catch [System.Threading.AbandonedMutexException] { $locked = $true }
  if (!$locked) { throw 'Another Elite Vision installation or removal is running.' }
if (Get-Process -Name EliteVision* -ErrorAction SilentlyContinue) { throw 'Close Elite Vision before uninstalling.' }
$target = Join-Path $env:LOCALAPPDATA 'Programs\EliteVision\505'
if (Test-Path $target) { Remove-Item -LiteralPath $target -Recurse -Force }
$link = Join-Path ([Environment]::GetFolderPath('Programs')) 'Elite Vision.lnk'
if (Test-Path $link) {
  $shell = New-Object -ComObject WScript.Shell
  if ($shell.CreateShortcut($link).TargetPath -eq (Join-Path $target 'EliteVision505.exe')) { Remove-Item -LiteralPath $link }
}
Write-Output 'Application removed. Personal library retained.'

} finally {
  if ($locked) { $mutex.ReleaseMutex() }
  $mutex.Dispose()
}
