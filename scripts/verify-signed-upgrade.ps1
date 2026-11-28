# Verify archive identity against installed package before attempting an update.
# No install, uninstall, signing, key access or data extraction.
[CmdletBinding()]
param(
 [Parameter(Mandatory=$true)][string]$Apk,
 [Parameter(Mandatory=$true)][ValidatePattern('^[a-fA-F0-9]{64}$')][string]$ExpectedSigner,
 [string]$Serial
)
$ErrorActionPreference='Stop'
$pkg='es.cinemazero'
$adb=(Get-Command adb -ErrorAction Stop).Source
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}elseif($env:ANDROID_SDK_ROOT){$env:ANDROID_SDK_ROOT}else{Join-Path $env:LOCALAPPDATA 'Android\Sdk'}
$tools=Join-Path $sdk 'build-tools\36.0.0'
$signer=Join-Path $tools 'apksigner.bat'
$aapt=Join-Path $tools 'aapt.exe'
if(!(Test-Path -LiteralPath $Apk -PathType Leaf)){throw 'APK not found'}
$prefix=@();if($Serial){$prefix=@('-s',$Serial)}
function Run([string]$Program,[string[]]$Arguments){
 $out=& $Program @Arguments 2>&1
 if($LASTEXITCODE -ne 0){throw ('Command failed: '+$Program)}
 return ($out -join [Environment]::NewLine)
}
function Identity([string]$File){
 $cert=Run $signer @('verify','--print-certs',$File)
 $matches=[regex]::Matches($cert,'(?m)^Signer #\d+ certificate SHA-256 digest:\s*([a-fA-F0-9]{64})\s*$')
 if($matches.Count -ne 1){throw 'Expected exactly one verified signer'}
 $badging=Run $aapt @('dump','badging',$File)
 $m=[regex]::Match($badging,"(?m)^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'")
 if(!$m.Success){throw 'Missing package identity'}
 return @{package=$m.Groups[1].Value;versionCode=[long]$m.Groups[2].Value;versionName=$m.Groups[3].Value;signer=$matches[0].Groups[1].Value.ToLowerInvariant();debuggable=($badging -match '(?m)^application-debuggable')}
}
$tmp=Join-Path ([IO.Path]::GetTempPath()) ('cinema-apk-'+[Guid]::NewGuid().ToString('N')+'.apk')
try {
 $paths=(Run $adb ($prefix+@('shell','pm','path',$pkg))) -split '\r?\n'
 $base=@($paths | Where-Object {$_ -match '^package:.*/base\.apk$'})
 if($base.Count -ne 1){throw 'Exactly one installed base APK required'}
 $null=Run $adb ($prefix+@('pull',$base[0].Substring(8),$tmp))
 $old=Identity $tmp;$new=Identity (Resolve-Path -LiteralPath $Apk).Path
 if($old.package -ne $pkg -or $new.package -ne $pkg -or $old.debuggable -or $new.debuggable){throw 'Not a non-debug Cinema Pro upgrade'}
 if($old.signer -ne $ExpectedSigner.ToLowerInvariant() -or $new.signer -ne $old.signer){throw 'Signer mismatch: do not uninstall or replace the production certificate'}
 if($new.versionCode -le $old.versionCode){throw 'Version must increase'}
 [ordered]@{package=$pkg;installedVersion=$old.versionName;candidateVersion=$new.versionName;installedCode=$old.versionCode;candidateCode=$new.versionCode;sameSigner=$true;candidateSha256=(Get-FileHash -LiteralPath $Apk -Algorithm SHA256).Hash.ToLowerInvariant();installationPerformed=$false;dataRetentionVerified=$false} | ConvertTo-Json
} finally {Remove-Item -LiteralPath $tmp -Force -ErrorAction SilentlyContinue}
