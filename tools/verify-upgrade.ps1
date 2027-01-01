$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$false
$proof=Join-Path $env:RUNNER_TEMP 'upgrade-proof.txt'
function Note([string]$s) { Write-Host $s; Add-Content -LiteralPath $proof -Value $s }
function Check-Archive($file) {
    $side=$file.FullName+'.sha256'
    if (!(Test-Path -LiteralPath $side)) { throw 'Missing checksum sidecar' }
    $expected=((Get-Content -LiteralPath $side -Raw).Trim() -split '\s+')[0].ToLowerInvariant()
    if ($expected -notmatch '^[0-9a-f]{64}$') { throw 'Invalid checksum' }
    if ((Get-FileHash -Algorithm SHA256 -LiteralPath $file.FullName).Hash.ToLowerInvariant() -ne $expected) { throw 'Archive checksum mismatch' }
    Note ("Verified SHA256 "+$file.Name+" "+$expected)
}
function Install-Version($dir,$version) {
    $script=@(Get-ChildItem -Path $dir -Filter Install.ps1 -File -Recurse)
    if ($script.Count -ne 1) { throw "Expected one installer for $version" }
    & powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File $script[0].FullName | Out-Host
    if ($LASTEXITCODE -ne 0) { throw "Install failed: $version" }
    $linkPath=Join-Path ([Environment]::GetFolderPath('Programs')) 'Elite Vision.lnk'
    $shell=New-Object -ComObject WScript.Shell
    $exe=Join-Path $env:LOCALAPPDATA "Programs\EliteVision\$version\EliteVision$version.exe"
    if (!(Test-Path -LiteralPath $exe) -or !(Test-Path -LiteralPath $linkPath) -or $shell.CreateShortcut($linkPath).TargetPath -ne $exe) { throw "Working executable/shortcut mismatch: $version" }
    Note "Installed $version with correct Start menu shortcut"
    return $exe
}
$manifest=Invoke-RestMethod 'https://raw.githubusercontent.com/blbaeten-lab/FreeViewTV/main/windows-update.json'
if ($manifest.version -ne 505 -or $manifest.archive -ne 'https://github.com/blbaeten-lab/FreeViewTV/releases/download/windows-505/EliteVision-505-Windows-x64.zip') { throw 'Commercial baseline changed; stop and inspect' }
$oldRoot=Join-Path $env:RUNNER_TEMP 'win505'
$newRoot=Join-Path $env:RUNNER_TEMP 'win510'
$oldZip=Join-Path $env:RUNNER_TEMP 'EliteVision-505-Windows-x64.zip'
Invoke-WebRequest -Uri $manifest.archive -OutFile $oldZip
Invoke-WebRequest -Uri $manifest.checksum -OutFile ($oldZip+'.sha256')
Check-Archive (Get-Item -LiteralPath $oldZip)
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $oldZip).Hash.ToLowerInvariant() -ne 'f34aad4185dfeb29ab5a83a46782a34d5db21e3f31bd1fb28f8100ed7701471f') {throw 'Baseline digest changed'}
$new=@(Get-ChildItem "$env:RUNNER_TEMP/candidate" -Filter 'EliteVision-510-Windows-x64.zip' -File -Recurse)
$src=@(Get-ChildItem "$env:RUNNER_TEMP/candidate" -Filter 'EliteVision-510-Windows-Project.zip' -File -Recurse)
if ($new.Count -ne 1 -or $src.Count -ne 1) { throw 'Expected one exact runtime and source candidate' }
Check-Archive $new[0]
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $new[0].FullName).Hash.ToLowerInvariant() -ne $env:EXPECTED_RUNTIME_SHA) { throw 'Exact candidate runtime digest changed' }
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $src[0].FullName).Hash.ToLowerInvariant() -ne $env:EXPECTED_SOURCE_SHA) { throw 'Exact candidate source digest changed' }
Expand-Archive -LiteralPath $oldZip -DestinationPath $oldRoot
Expand-Archive -LiteralPath $new[0].FullName -DestinationPath $newRoot
$sourceRoot=Join-Path $env:RUNNER_TEMP 'win510-source'
Expand-Archive -LiteralPath $src[0].FullName -DestinationPath $sourceRoot
$oldExe=Install-Version $oldRoot 505
$oldSource=@(Get-ChildItem "$env:RUNNER_TEMP/stable-source" -Filter 'EliteVision-505-Windows-Project.zip' -Recurse -File)
if ($oldSource.Count -ne 1) { throw 'Stable source missing' }
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $oldSource[0].FullName).Hash.ToLowerInvariant() -ne 'd102b1b4ab3563ae409f219820a15689f873c938e7d420547b283ce8295fab78') { throw 'Stable source digest changed' }
$oldSourceRoot=Join-Path $env:RUNNER_TEMP 'win505-source'
Expand-Archive -LiteralPath $oldSource[0].FullName -DestinationPath $oldSourceRoot
$env:ELITE_TEST_SOURCE=$oldSourceRoot
python tools/seed_library.py
if ($LASTEXITCODE -ne 0){throw 'Synthetic library setup failed'}
$db=Get-Content -LiteralPath (Join-Path $env:RUNNER_TEMP 'elite-test-data-path.txt') -Raw
$db=$db.Trim()
$offline=Join-Path $env:LOCALAPPDATA 'EliteVision\Offline'
New-Item -ItemType Directory -Force -Path $offline | Out-Null
$marker=Join-Path $offline 'synthetic-preservation-marker.txt'
Set-Content -LiteralPath $marker -Value 'Local synthetic test data'
$dbHash=(Get-FileHash -LiteralPath $db).Hash
$markerHash=(Get-FileHash -LiteralPath $marker).Hash
$newExe=Install-Version $newRoot 510
if (!(Test-Path -LiteralPath $oldExe) -or (Get-FileHash -LiteralPath $db).Hash -ne $dbHash -or !(Test-Path -LiteralPath $marker) -or (Get-FileHash -LiteralPath $marker).Hash -ne $markerHash) {throw 'Previous installation or user data changed'}
Note '505-to-510 installation preserved old executable and synthetic library/offline data'
$env:ELITE_TEST_SOURCE=$sourceRoot
python tools/check_artwork.py $db
if ($LASTEXITCODE -ne 0){throw 'Existing raw relative logo repair failed'}
if ((Get-FileHash -LiteralPath $db).Hash -ne $dbHash){throw 'Read-time artwork verification modified library'}
Note 'Existing raw relative poster resolved without reimport or catalog mutation'

$env:ELITE_SMOKE_LOG=Join-Path $env:RUNNER_TEMP 'installed-smoke.log'
$env:ELITE_SMOKE_SCREENSHOTS=Join-Path $env:RUNNER_TEMP 'installed-visuals'
$process=Start-Process -FilePath $newExe -ArgumentList '--smoke-test' -WorkingDirectory (Split-Path $newExe) -Wait -PassThru
if ($process.ExitCode -ne 0 -or !(Test-Path -LiteralPath $env:ELITE_SMOKE_LOG) -or !(Select-String -LiteralPath $env:ELITE_SMOKE_LOG -Pattern 'Smoke test passed' -Quiet)) {throw 'Installed executable smoke failed'}
Note 'Installed 510 executable smoke passed'
# Reinstall current version and reject an accidental downgrade; preserve data in both cases.
$newExe=Install-Version $newRoot 510
$oldScript=@(Get-ChildItem -Path $oldRoot -Filter Install.ps1 -File -Recurse)[0]
$downgradeOutput=(& powershell.exe -NoProfile -NonInteractive -ExecutionPolicy Bypass -File $oldScript.FullName 2>&1 | Out-String)
$downgradeCode=$LASTEXITCODE
if ($downgradeCode -eq 0 -or $downgradeOutput -notmatch 'Downgrade refused') {throw 'Older installer did not explicitly refuse the downgrade'}
Note 'Older installer explicitly refused downgrade as expected'
$shortcut=(New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path ([Environment]::GetFolderPath('Programs')) 'Elite Vision.lnk')).TargetPath
if ($shortcut -ne $newExe -or (Get-FileHash -LiteralPath $db).Hash -ne $dbHash -or !(Test-Path $marker) -or (Get-FileHash -LiteralPath $marker).Hash -ne $markerHash) {throw 'Downgrade refusal or data retention failed'}
Note 'Reinstall and downgrade refusal passed; original data unchanged.'
python tools/check_credits_refresh.py $db
if ($LASTEXITCODE -ne 0) { throw 'Existing library compatible movie credits refresh proof failed' }
if ((Get-FileHash -LiteralPath $db).Hash -ne $dbHash) { throw 'Credits test altered the preserved synthetic original' }
Note 'Normal refresh on an isolated copy preserved title identity, favorites and resume; no forced reimport or original database mutation.'

# The expected rejected downgrade was verified above; all gates passed.
exit 0
