# Local read-only Android observations; never installs, resets or signs anything.
[CmdletBinding()]
param(
 [Parameter(Mandatory=$true)][string]$Apk,
 [Parameter(Mandatory=$true)][ValidatePattern('^[a-fA-F0-9]{40}$')][string]$Commit,
 [Parameter(Mandatory=$true)][string]$OutputDirectory,
 [ValidateRange(1,1440)][int]$Minutes=120,
 [ValidateRange(15,600)][int]$IntervalSeconds=60,
 [string]$Serial
)
$ErrorActionPreference='Stop'
$adb=(Get-Command adb -ErrorAction Stop).Source
$pkg='es.cinemazero'
if(-not (Test-Path -LiteralPath $Apk -PathType Leaf)){throw 'APK not found'}
if(Test-Path -LiteralPath $OutputDirectory){throw 'Use a new evidence directory; existing evidence is not overwritten'}
$prefix=@()
if($Serial){$prefix=@('-s',$Serial)}
function Read-Adb([string[]]$Arguments){
 $output=& $adb @prefix @Arguments 2>&1
 if($LASTEXITCODE -ne 0){throw ('ADB failed: '+($Arguments -join ' '))}
 return ($output -join [Environment]::NewLine)
}
if((Read-Adb @('get-state')).Trim() -ne 'device'){throw 'Connect and authorize one device, or specify -Serial'}
$model=(Read-Adb @('shell','getprop','ro.product.model')).Trim()
$sdk=(Read-Adb @('shell','getprop','ro.build.version.sdk')).Trim()
$info=Read-Adb @('shell','dumpsys','package',$pkg)
$version=[regex]::Match($info,'(?m)^\s*versionCode=(\d+)').Groups[1].Value
if(-not $version){throw 'Cinema Pro is not installed'}
# Establish binary identity before measuring. For a split install, test the exact base APK.
$apkHash=(Get-FileHash -LiteralPath $Apk -Algorithm SHA256).Hash.ToLowerInvariant()
$basePaths=@((Read-Adb @('shell','pm','path',$pkg)) -split '\r?\n' | Where-Object {$_ -match '^package:.*/base\.apk
$dir=(Resolve-Path -LiteralPath $OutputDirectory).Path
$identity=[ordered]@{schema=1;commit=$Commit.ToLowerInvariant();suppliedApkSha256=(Get-FileHash -LiteralPath $Apk -Algorithm SHA256).Hash.ToLowerInvariant();device=$model;androidApi=$sdk;installedVersionCode=$version;installedBinaryVerified=$true;installedBaseSha256=$installedHash;startedAt=[DateTimeOffset]::UtcNow.ToString('o');requestedMinutes=$Minutes;intervalSeconds=$IntervalSeconds;status='collecting';productionCertified=$false}
$identity | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $dir 'session.json') -Encoding UTF8
$watch=[Diagnostics.Stopwatch]::StartNew()
$completed=$false
try {
 do {
  $stamp=[DateTimeOffset]::UtcNow.ToString('o')
  $battery=Read-Adb @('shell','dumpsys','battery')
  $mem=Read-Adb @('shell','dumpsys','meminfo',$pkg)
  $cpu=Read-Adb @('shell','dumpsys','cpuinfo')
  $processLine=($cpu -split '\r?\n' | Where-Object {$_ -match '/es\.cinemazero(?:\s|:|$)'} | Select-Object -First 1)
  $level=[regex]::Match($battery,'(?m)^\s*level:\s*(\d+)').Groups[1].Value
  $temp=[regex]::Match($battery,'(?m)^\s*temperature:\s*(-?\d+)').Groups[1].Value
  $pss=[regex]::Match($mem,'(?m)^\s*TOTAL PSS:\s*(\d+)').Groups[1].Value
  $thermal=$null
  try{$thermal=[regex]::Match((Read-Adb @('shell','dumpsys','thermalservice')),'(?mi)^\s*Thermal Status:\s*(\d+)').Groups[1].Value}catch{}
  $pidValue=$null
  try{$pidValue=(Read-Adb @('shell','pidof',$pkg)).Trim()}catch{}
  $cpuValue=[regex]::Match([string]$processLine,'^\s*(\d+(?:\.\d+)?)%').Groups[1].Value
  $sample=[ordered]@{at=$stamp;elapsedSeconds=[math]::Round($watch.Elapsed.TotalSeconds,2);processPresent=[bool]$pidValue;pid=$pidValue;batteryPercent=if($level){[int]$level}else{$null};batteryTemperatureTenthsC=if($temp){[int]$temp}else{$null};pssKiB=if($pss){[long]$pss}else{$null};cpuPercent=if($cpuValue){[double]::Parse($cpuValue,[Globalization.CultureInfo]::InvariantCulture)}else{$null};thermalStatus=if($thermal){[int]$thermal}else{$null}}
  ($sample | ConvertTo-Json -Compress) | Add-Content -LiteralPath (Join-Path $dir 'samples.jsonl') -Encoding UTF8
  if($watch.Elapsed.TotalMinutes -ge $Minutes){break}
  Start-Sleep -Seconds ([math]::Min($IntervalSeconds,[math]::Max(1,[math]::Ceiling($Minutes*60-$watch.Elapsed.TotalSeconds))))
 } while($true)
 $completed=$true
}finally{
 $identity['finishedAt']=[DateTimeOffset]::UtcNow.ToString('o')
 $identity['actualSeconds']=[math]::Round($watch.Elapsed.TotalSeconds,2)
 $identity['status']=if($completed){'collected_not_reviewed'}else{'interrupted'}
 $identity | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $dir 'session.json') -Encoding UTF8
}
Write-Host "Evidence collected locally: $dir. No certification implied. Measure FPS, frame drops, end-to-end latency, sync, reconnection and signed upgrade separately."
})
if($basePaths.Count -ne 1){throw 'Installed base APK identity unavailable'}
$tmp=Join-Path ([IO.Path]::GetTempPath()) ('cinema-evidence-'+[Guid]::NewGuid().ToString('N')+'.apk')
try {
 $null=Read-Adb @('pull',$basePaths[0].Substring(8),$tmp)
 $installedHash=(Get-FileHash -LiteralPath $tmp -Algorithm SHA256).Hash.ToLowerInvariant()
 if($installedHash -ne $apkHash){throw 'Installed APK does not match supplied candidate; no measurements recorded'}
} finally {Remove-Item -LiteralPath $tmp -Force -ErrorAction SilentlyContinue}
New-Item -ItemType Directory -Path $OutputDirectory | Out-Null
$dir=(Resolve-Path -LiteralPath $OutputDirectory).Path
$identity=[ordered]@{schema=1;commit=$Commit.ToLowerInvariant();suppliedApkSha256=(Get-FileHash -LiteralPath $Apk -Algorithm SHA256).Hash.ToLowerInvariant();device=$model;androidApi=$sdk;installedVersionCode=$version;installedBinaryVerified=$false;startedAt=[DateTimeOffset]::UtcNow.ToString('o');requestedMinutes=$Minutes;intervalSeconds=$IntervalSeconds;status='collecting';productionCertified=$false}
$identity | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $dir 'session.json') -Encoding UTF8
$watch=[Diagnostics.Stopwatch]::StartNew()
$completed=$false
try {
 do {
  $stamp=[DateTimeOffset]::UtcNow.ToString('o')
  $battery=Read-Adb @('shell','dumpsys','battery')
  $mem=Read-Adb @('shell','dumpsys','meminfo',$pkg)
  $cpu=Read-Adb @('shell','dumpsys','cpuinfo')
  $processLine=($cpu -split '\r?\n' | Where-Object {$_ -match '/es\.cinemazero(?:\s|:|$)'} | Select-Object -First 1)
  $level=[regex]::Match($battery,'(?m)^\s*level:\s*(\d+)').Groups[1].Value
  $temp=[regex]::Match($battery,'(?m)^\s*temperature:\s*(-?\d+)').Groups[1].Value
  $pss=[regex]::Match($mem,'(?m)^\s*TOTAL PSS:\s*(\d+)').Groups[1].Value
  $sample=[ordered]@{at=$stamp;elapsedSeconds=[math]::Round($watch.Elapsed.TotalSeconds,2);batteryPercent=$level;batteryTemperatureTenthsC=$temp;pssKiB=$pss;cpuLine=$processLine}
  ($sample | ConvertTo-Json -Compress) | Add-Content -LiteralPath (Join-Path $dir 'samples.jsonl') -Encoding UTF8
  if($watch.Elapsed.TotalMinutes -ge $Minutes){break}
  Start-Sleep -Seconds ([math]::Min($IntervalSeconds,[math]::Max(1,[math]::Ceiling($Minutes*60-$watch.Elapsed.TotalSeconds))))
 } while($true)
 $completed=$true
}finally{
 $identity['finishedAt']=[DateTimeOffset]::UtcNow.ToString('o')
 $identity['actualSeconds']=[math]::Round($watch.Elapsed.TotalSeconds,2)
 $identity['status']=if($completed){'collected_not_reviewed'}else{'interrupted'}
 $identity | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $dir 'session.json') -Encoding UTF8
}
Write-Host "Evidence collected locally: $dir. No certification implied. Measure FPS, frame drops, latency, sync, reconnection, thermal status and signed upgrade separately."
