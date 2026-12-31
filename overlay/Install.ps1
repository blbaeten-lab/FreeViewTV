$ErrorActionPreference = 'Stop'
$identity = [System.Security.Principal.WindowsIdentity]::GetCurrent().User.Value
$mutex = New-Object System.Threading.Mutex($false, "Local\EliteVision-Install-$identity")
$locked = $false
try {
  try { $locked = $mutex.WaitOne(0) } catch [System.Threading.AbandonedMutexException] { $locked = $true }
  if (!$locked) { throw 'Another Elite Vision installation or removal is running.' }
$source = Join-Path $PSScriptRoot 'EliteVision503'
if (!(Test-Path (Join-Path $source 'EliteVision503.exe')) -or !(Test-Path (Join-Path $source '_internal'))) { throw 'Extract the full release ZIP first.' }
$base = Join-Path $env:LOCALAPPDATA 'Programs\EliteVision'
$target = Join-Path $base '503'
# Refuse to replace a newer active Start menu shortcut.
$existingLink = Join-Path ([Environment]::GetFolderPath('Programs')) 'Elite Vision.lnk'
if (Test-Path -LiteralPath $existingLink) {
  $existingShell = New-Object -ComObject WScript.Shell
  $existingExe = $existingShell.CreateShortcut($existingLink).TargetPath
  if ((Test-Path -LiteralPath $existingExe -PathType Leaf) -and ([IO.Path]::GetFileName($existingExe) -match '^EliteVision([0-9]{1,9})\.exe$') -and ([int]$Matches[1] -gt 503)) { throw 'A newer Elite Vision version is already active. Downgrade refused.' }
}
if (Get-Process -Name EliteVision* -ErrorAction SilentlyContinue) { throw 'Close Elite Vision before installing.' }
New-Item -ItemType Directory -Force -Path $base | Out-Null
$stage = Join-Path $base ('stage-' + [guid]::NewGuid().ToString('N'))
$backup = Join-Path $base ('backup-' + [guid]::NewGuid().ToString('N'))
try {
  New-Item -ItemType Directory -Path $stage | Out-Null
  # Check space on the actual installation volume before copying or activating anything.
  $bytes = (Get-ChildItem -LiteralPath $source -File -Recurse -Force | Measure-Object -Property Length -Sum).Sum
  $drive = [IO.DriveInfo]::new([IO.Path]::GetPathRoot($base))
  if ($drive.AvailableFreeSpace -lt ($bytes + 32MB)) { throw 'Insufficient free storage on the installation drive.' }
  # Bound the copy itself; on timeout terminate only robocopy, before activation.
  # Robocopy exit codes 0-7 are successful. /MT:8 /R:1 /W:1
  $copyInfo = New-Object System.Diagnostics.ProcessStartInfo
  $copyInfo.FileName = Join-Path $env:SystemRoot 'System32\robocopy.exe'
  $copyInfo.Arguments = '"' + $source + '" "' + $stage + '" /E /MT:8 /R:1 /W:1 /NFL /NDL /NJH /NJS /NP'
  $copyInfo.UseShellExecute = $false
  $copyInfo.CreateNoWindow = $true
  $copyProcess = New-Object System.Diagnostics.Process
  $copyProcess.StartInfo = $copyInfo
  try {
    if (!$copyProcess.Start()) { throw 'Could not start application copy.' }
    if (!$copyProcess.WaitForExit(300000)) {
      try { $copyProcess.Kill() } catch { if (!$copyProcess.HasExited) { throw } }
      $copyProcess.WaitForExit()
      throw 'Application copy exceeded five minutes. Previous installation was not replaced.'
    }
    $copyCode = $copyProcess.ExitCode
    if ($copyCode -ge 8) { throw "Application copy failed (robocopy $copyCode)." }
  } finally { $copyProcess.Dispose() }
  if (!(Test-Path (Join-Path $stage 'EliteVision503.exe')) -or !(Test-Path (Join-Path $stage '_internal'))) { throw 'Incomplete staged application.' }
  $activated = $false
  $menu = [Environment]::GetFolderPath('Programs')
  $linkPath = Join-Path $menu 'Elite Vision.lnk'
  $linkBackup = Join-Path $base ('shortcut-' + [guid]::NewGuid().ToString('N') + '.lnk')
  $hadLink = Test-Path -LiteralPath $linkPath
  if ($hadLink) { Copy-Item -LiteralPath $linkPath -Destination $linkBackup }
  try {
  if (Test-Path $target) { Move-Item -LiteralPath $target -Destination $backup }
  Move-Item -LiteralPath $stage -Destination $target
  $activated = $true
  $menu = [Environment]::GetFolderPath('Programs')
  $shell = New-Object -ComObject WScript.Shell
  $link = $shell.CreateShortcut($linkPath)
  $link.TargetPath = Join-Path $target 'EliteVision503.exe'
  $link.WorkingDirectory = $target
  $link.Save()
  } catch {
    if ($activated -and (Test-Path $target)) { Remove-Item -LiteralPath $target -Recurse -Force }
    if (Test-Path $backup) { Move-Item -LiteralPath $backup -Destination $target }
    if ($hadLink) { Copy-Item -LiteralPath $linkBackup -Destination $linkPath -Force } elseif (Test-Path -LiteralPath $linkPath) { Remove-Item -LiteralPath $linkPath -Force }
    throw
  } finally {
    if (Test-Path -LiteralPath $linkBackup) { Remove-Item -LiteralPath $linkBackup -Force }
  }
  if (Test-Path $backup) { Remove-Item -LiteralPath $backup -Recurse -Force }
} finally {
  if (Test-Path $stage) { Remove-Item -LiteralPath $stage -Recurse -Force }
}
Write-Output 'Installed for current user. Open Elite Vision from Start.'

} finally {
  if ($locked) { $mutex.ReleaseMutex() }
  $mutex.Dispose()
}

exit 0
