param([Parameter(Mandatory)][string]$Artifact,[Parameter(Mandatory)][string]$Evidence)
$ErrorActionPreference='Stop'
$Evidence=[IO.Path]::GetFullPath($Evidence)
New-Item -ItemType Directory -Force -Path $Evidence | Out-Null
$matches=@(Get-ChildItem -LiteralPath $Artifact -Recurse -File -Filter 'EliteVision-508-Windows-x64.zip')
if ($matches.Count -ne 1) { throw 'Expected exactly one validated Windows508 ZIP' }
$archive=$matches[0].FullName
function Get-Sha([string]$P) { (Get-FileHash -LiteralPath $P -Algorithm SHA256).Hash.ToLower() }
if ((Get-Sha $archive) -ne 'e4ee5225a4f14ae954ea4561bf0e331e0a77b623c51a6ee74ee1f78e72f5c76a') { throw 'Original candidate ZIP checksum mismatch' }
$copy=Join-Path $env:RUNNER_TEMP ("elite-dll-proof-"+[guid]::NewGuid().ToString('N'))
Expand-Archive -LiteralPath $archive -DestinationPath $copy
$pins=Get-Content -Raw (Join-Path $PSScriptRoot 'qt-replace-pins.json') | ConvertFrom-Json -AsHashtable
foreach ($k in $pins.Keys) { if ((Get-Sha (Join-Path $copy $k)) -ne $pins[$k]) { throw "Unexpected original file $k" } }
$exe=Join-Path $copy 'EliteVision508/EliteVision508.exe'
$qt=Join-Path $copy 'EliteVision508/_internal/PySide6'
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class ResourceProof {
 [DllImport("kernel32.dll", CharSet=CharSet.Unicode, SetLastError=true)] public static extern IntPtr BeginUpdateResource(string file, bool deleteExisting);
 [DllImport("kernel32.dll", CharSet=CharSet.Unicode, SetLastError=true)] public static extern bool UpdateResource(IntPtr update, IntPtr type, string name, ushort language, byte[] data, uint size);
 [DllImport("kernel32.dll", CharSet=CharSet.Unicode, SetLastError=true)] public static extern bool EndUpdateResource(IntPtr update, bool discard);
 public static void Mark(string file) {
  IntPtr h=BeginUpdateResource(file,false);
  if(h==IntPtr.Zero) throw new System.ComponentModel.Win32Exception();
  byte[] marker=System.Text.Encoding.UTF8.GetBytes("EliteVision isolated user replacement diagnostic v1");
  if(!UpdateResource(h,new IntPtr(10),"ELITE_USER_REPLACEMENT_PROOF",0,marker,(uint)marker.Length)) { int e=Marshal.GetLastWin32Error(); EndUpdateResource(h,true); throw new System.ComponentModel.Win32Exception(e); }
  if(!EndUpdateResource(h,false)) throw new System.ComponentModel.Win32Exception();
 }
}
'@
$targets=@('Qt6Core.dll','avutil-59.dll')
function Invoke-Proof([string]$Label) {
  $env:ELITE_SMOKE_LOG=Join-Path $Evidence "$Label-smoke.log"
  $env:ELITE_SMOKE_SCREENSHOTS=Join-Path $copy "$Label-visuals"
  $env:QT_MEDIA_BACKEND='ffmpeg'
  $p=Start-Process -FilePath $exe -ArgumentList '--smoke-test' -WorkingDirectory (Split-Path $exe) -PassThru
  $watch=[Diagnostics.Stopwatch]::StartNew()
  $seen=@{}
  try {
    while (!$p.HasExited) {
      if ($watch.Elapsed.TotalSeconds -gt 300) { throw "Frozen smoke timed out: $Label" }
      try {
        $p.Refresh()
        foreach ($m in $p.Modules) {
          if ($targets -contains $m.ModuleName) {
            $expected=Join-Path $qt $m.ModuleName
            if (![string]::Equals([IO.Path]::GetFullPath($m.FileName),[IO.Path]::GetFullPath($expected),[StringComparison]::OrdinalIgnoreCase)) { throw "Loader used unexpected DLL $($m.ModuleName)" }
            $seen[$m.ModuleName]=@{path=("_internal/PySide6/"+$m.ModuleName);sha256=(Get-Sha $expected)}
          }
        }
      } catch [System.ComponentModel.Win32Exception] { if (!$p.HasExited) { Start-Sleep -Milliseconds 20 } }
      Start-Sleep -Milliseconds 35
      $p.Refresh()
    }
    $seen | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $Evidence "$Label-loaded-modules.json")
    if ($p.ExitCode -ne 0) { throw "Frozen smoke failed: $Label, $($p.ExitCode)" }
    foreach ($n in $targets) { if (!$seen.ContainsKey($n)) { throw "No live DLL load evidence for $Label $n" } }
    $log=Get-Content -Raw $env:ELITE_SMOKE_LOG
    foreach ($required in @('Smoke test passed','Qt desktop smoke passed','Confirm actual video frames','Portable frozen Main10 exact 18,432 native 10-bit samples verified.')) { if (!$log.Contains($required)) { throw "Missing actual playback evidence: $required" } }
    return $seen
  } finally { if (!$p.HasExited) { $p.Kill(); $p.WaitForExit() }; $p.Dispose() }
}
$a=Invoke-Proof 'original'
foreach ($n in $targets) {
  $f=Join-Path $qt $n
  [ResourceProof]::Mark($f)
  if ((Get-Sha $f) -eq $a[$n].sha256) { throw "Resource marker failed to change bytes: $n" }
}
$b=Invoke-Proof 'resource-modified'
foreach ($n in $targets) { if ($a[$n].sha256 -eq $b[$n].sha256) { throw "Runtime did not load byte-different DLL: $n" } }
if ((Get-Sha $exe) -ne $pins['EliteVision508/EliteVision508.exe']) { throw 'Frozen application executable changed' }
@{result='PASS';scope='Two byte-different ABI-preserving PE resource changes loaded by unchanged app; not source recompilation or general replacement proof';original=$a;modified=$b;application_sha256=(Get-Sha $exe)} | ConvertTo-Json -Depth 7 | Set-Content (Join-Path $Evidence 'result.json')
Remove-Item -Recurse -Force -LiteralPath $copy
