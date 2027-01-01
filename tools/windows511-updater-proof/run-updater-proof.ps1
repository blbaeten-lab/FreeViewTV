param(
 [Parameter(Mandatory=$true)][string]$OldSource,
 [Parameter(Mandatory=$true)][string]$Candidate,
 [Parameter(Mandatory=$true)][string]$CandidateSHA,
 [Parameter(Mandatory=$true)][string]$Evidence
)
$ErrorActionPreference='Stop'
New-Item -ItemType Directory -Path $Evidence -Force | Out-Null
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $Candidate).Hash.ToLowerInvariant() -ne $CandidateSHA) { throw 'Validated candidate archive changed' }
$base = Join-Path $env:LOCALAPPDATA 'Programs\EliteVision'
$oldExe = Join-Path $base '510\EliteVision510.exe'
$newExe = Join-Path $base '511\EliteVision511.exe'
# Never interact with any preexisting user installation. Hosted runner only.
if ((Test-Path -LiteralPath $oldExe) -or (Test-Path -LiteralPath $newExe)) { throw 'Runner already has an installed version; refuse to touch it' }
$oldZip = Join-Path $env:RUNNER_TEMP 'old-510-runtime.zip'
$oldFolder = Join-Path $env:RUNNER_TEMP 'old-510-runtime'
curl.exe --fail --location --retry 2 --silent --show-error 'https://github.com/blbaeten-lab/FreeViewTV/releases/download/windows-510/EliteVision-510-Windows-x64.zip' --output $oldZip
if ($LASTEXITCODE -ne 0) { throw 'Could not fetch exact published 510' }
if ((Get-FileHash -LiteralPath $oldZip -Algorithm SHA256).Hash.ToLowerInvariant() -ne 'fb2ee13b2f7c0021eac100f8f3c21b5b68dee83d2a7bca60391f6048178058b9') { throw 'Published 510 bytes changed' }
Expand-Archive -LiteralPath $oldZip -DestinationPath $oldFolder
& powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File (Join-Path $oldFolder 'Install.ps1') 2>&1 | Tee-Object (Join-Path $Evidence 'old-install.log')
if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath $oldExe)) { throw 'Exact 510 installation failed' }
$oldHash=(Get-FileHash -LiteralPath $oldExe -Algorithm SHA256).Hash
$env:PYTHONPATH=$OldSource
$env:QT_QPA_PLATFORM='offscreen'
$env:PYTHONUTF8='1'
function Copy-UpdateLogs {
 $fixture=Join-Path $Evidence 'fixture.json'
 if (Test-Path -LiteralPath $fixture) {
  $db=(Get-Content -LiteralPath $fixture -Raw | ConvertFrom-Json).db
  $dir=Split-Path $db
  Get-ChildItem -LiteralPath $dir -Recurse -File -ErrorAction SilentlyContinue |
   Where-Object {$_.Name -in @('update-install.log','install-stdout.log','install-stderr.log')} |
   ForEach-Object {Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $Evidence $_.Name) -Force -ErrorAction SilentlyContinue}
 }
}
try {
 python (Join-Path $PSScriptRoot 'drive_update.py') $Candidate $oldExe $Evidence $CandidateSHA 2>&1 | Tee-Object (Join-Path $Evidence 'driver-console.log')
 if ($LASTEXITCODE -ne 0 -or !(Test-Path -LiteralPath (Join-Path $Evidence 'driver-done.txt'))) { throw 'Exact source UI driver did not complete native handoff' }
 $deadline=[DateTime]::UtcNow.AddSeconds(180)
 $finished=$false
 $updateLog=Join-Path $Evidence 'update-install.log'
 while ([DateTime]::UtcNow -lt $deadline) {
  Copy-UpdateLogs
  if ((Test-Path -LiteralPath $updateLog) -and (Select-String -LiteralPath $updateLog -SimpleMatch 'Update completed successfully' -Quiet)) {$finished=$true;break}
  Start-Sleep -Milliseconds 750
 }
 if (!$finished) { throw 'Actual native installer/new application did not acknowledge completion' }
 if (!(Select-String -LiteralPath $updateLog -SimpleMatch 'Installer exit code: 0' -Quiet) -or !(Select-String -LiteralPath $updateLog -SimpleMatch 'New application launched.' -Quiet)) { throw 'Native startup evidence incomplete' }
 if (!(Test-Path -LiteralPath $newExe) -or (Get-FileHash -LiteralPath $oldExe -Algorithm SHA256).Hash -ne $oldHash) { throw 'Previous install did not remain intact or new install missing' }
 $link=Join-Path ([Environment]::GetFolderPath('Programs')) 'Elite Vision.lnk'
 $shell=New-Object -ComObject WScript.Shell
 if ($shell.CreateShortcut($link).TargetPath -ne $newExe) { throw 'Shortcut not switched to exact 511' }
 if (@(Get-Process -Name 'EliteVision511' -ErrorAction SilentlyContinue | Where-Object {$_.Path -eq $newExe}).Count -lt 1) { throw 'Actual new packaged Windows 511 executable is not running' }
 python (Join-Path $PSScriptRoot 'check_preserved.py') $Evidence 2>&1 | Tee-Object (Join-Path $Evidence 'preservation.log')
 if ($LASTEXITCODE -ne 0) { throw 'Library preservation checks failed' }
 'PASS actual Update & Restart source UI, fixture manifest/checksum/download, visible handoff, native installer and packaged 511 startup; exact old installation and synthetic user data preserved.' | Tee-Object (Join-Path $Evidence 'result.txt')
} finally {
 Copy-UpdateLogs
 # Only the isolated hosted runner's exact test executable.
 Get-Process -Name 'EliteVision511' -ErrorAction SilentlyContinue | Where-Object {$_.Path -eq $newExe} | Stop-Process -Force -ErrorAction SilentlyContinue
}
