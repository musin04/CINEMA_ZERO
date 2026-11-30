# Read-only ADB sampler. Does not install, reset statistics, collect logcat,
# capture screen/audio or extract private files. Run only on a test device.
[CmdletBinding()]
param(
 [Parameter(Mandatory=$true)][ValidatePattern('^[a-f0-9]{40}$')][string]$Commit,
 [Parameter(Mandatory=$true)][string]$Apk,
 [Parameter(Mandatory=$true)][string]$Output,
 [ValidateRange(60,86400)][int]$Seconds=120,
 [ValidateRange(5,300)][int]$Interval=15,
 [string]$Serial
)
$ErrorActionPreference='Stop'
$adb=(Get-Command adb -ErrorAction Stop).Source
$pkg='es.cinemazero'
$prefix=@();if($Serial){$prefix=@('-s',$Serial)}
function Read-Adb([string[]]$Arguments){
 $out=& $adb @prefix @Arguments 2>&1
 if($LASTEXITCODE -ne 0){throw ('ADB failed: '+$Arguments[0])}
 return ($out -join "`n")
}
function Value([string]$Text,[string]$Pattern){
 $m=[regex]::Match($Text,$Pattern)
 if(!$m.Success){return $null}
 return [double]::Parse($m.Groups[1].Value,[Globalization.CultureInfo]::InvariantCulture)
}
$apkPath=(Resolve-Path -LiteralPath $Apk).Path
$hash=(Get-FileHash -LiteralPath $apkPath -Algorithm SHA256).Hash.ToLowerInvariant()
$null=Read-Adb @('get-state')
$model=(Read-Adb @('shell','getprop','ro.product.model')).Trim()
$os=(Read-Adb @('shell','getprop','ro.build.version.release')).Trim()
$api=(Read-Adb @('shell','getprop','ro.build.version.sdk')).Trim()
$packageInfo=Read-Adb @('shell','dumpsys','package',$pkg)
$version=Value $packageInfo '(?m)\bversionCode=(\d+)'
if($null -eq $version){throw 'Cinema Pro not installed'}
$start=[DateTimeOffset]::UtcNow
$watch=[Diagnostics.Stopwatch]::StartNew()
$samples=[Collections.Generic.List[object]]::new()
do {
 $battery=Read-Adb @('shell','dumpsys','battery')
 $mem=Read-Adb @('shell','dumpsys','meminfo',$pkg)
 $cpu=Read-Adb @('shell','dumpsys','cpuinfo')
 $thermal=Read-Adb @('shell','dumpsys','thermalservice')
 $sample=[ordered]@{
  elapsedSeconds=[math]::Round($watch.Elapsed.TotalSeconds,2)
  batteryPercent=(Value $battery '(?m)^\s*level:\s*(\d+)')
  batteryScale=(Value $battery '(?m)^\s*scale:\s*(\d+)')
  acPowered=($battery -match '(?m)^\s*AC powered:\s*true')
  usbPowered=($battery -match '(?m)^\s*USB powered:\s*true')
  wirelessPowered=($battery -match '(?m)^\s*Wireless powered:\s*true')
  pssKiB=(Value $mem '(?m)^\s*TOTAL PSS:\s*(\d+)')
  cpuPercent=(Value $cpu '(?m)^\s*([0-9.]+)%\s+\d+/es\.cinemazero:')
  thermalStatus=(Value $thermal '(?im)^\s*Thermal Status:\s*(\d+)')
 }
 $samples.Add([pscustomobject]$sample)
 if($watch.Elapsed.TotalSeconds -ge $Seconds){break}
 Start-Sleep -Seconds ([math]::Min($Interval,[math]::Max(1,$Seconds-[int]$watch.Elapsed.TotalSeconds)))
}while($true)
$watch.Stop()
[ordered]@{
 schema=1;commit=$Commit;candidateApkSha256=$hash
 installedApkIdentityVerified=$false
 device=$model;android=$os;api=$api;installedVersionCode=$version
 startedAt=$start.ToString('o');finishedAt=[DateTimeOffset]::UtcNow.ToString('o')
 samples=$samples;productionCertified=$false
 notes='Raw observations only. USB charging, missing values and unrelated processes invalidate some comparisons. RTT is not end-to-end video latency. Verify installed APK identity separately.'
}|ConvertTo-Json -Depth 6|Set-Content -LiteralPath $Output -Encoding UTF8
Write-Host 'Saved raw metrics. No physical acceptance was asserted.'
