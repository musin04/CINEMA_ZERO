# Build on an owner-controlled Windows machine. Never pass signing secrets as CLI arguments.
[CmdletBinding()]
param(
 [Parameter(Mandatory=$true)][ValidatePattern('^[a-f0-9]{40}$')][string]$Commit,
 [Parameter(Mandatory=$true)][ValidatePattern('^[a-fA-F0-9]{64}$')][string]$ExpectedSigner
)
$ErrorActionPreference='Stop'
function Invoke-Checked([string]$Program,[string[]]$Arguments){
 & $Program @Arguments
 if($LASTEXITCODE -ne 0){throw ('Command failed: '+$Program)}
}
$head=(& git rev-parse HEAD).Trim()
if($LASTEXITCODE -ne 0 -or $head -ne $Commit){throw 'Wrong checkout'}
if((& git status --porcelain --untracked-files=no)){throw 'Tracked files are not clean'}
foreach($name in @('NEXUS_KEYSTORE_PATH','NEXUS_KEYSTORE_PASSWORD','NEXUS_KEY_ALIAS','NEXUS_KEY_PASSWORD')){
 if(![Environment]::GetEnvironmentVariable($name)){throw ('Missing local signing configuration: '+$name)}
}
if(!(Test-Path -LiteralPath $env:NEXUS_KEYSTORE_PATH -PathType Leaf)){throw 'Keystore not found'}
$sdk=if($env:ANDROID_HOME){$env:ANDROID_HOME}elseif($env:ANDROID_SDK_ROOT){$env:ANDROID_SDK_ROOT}else{Join-Path $env:LOCALAPPDATA 'Android\Sdk'}
$tools=Join-Path $sdk 'build-tools\36.0.0'
Invoke-Checked 'node' @('quality/verify-gradle-wrapper.cjs')
Invoke-Checked 'node' @('quality/verify.cjs','--candidate')
$vendor=Join-Path ([IO.Path]::GetTempPath()) ('cinema-vendor-'+[Guid]::NewGuid().ToString('N'))
try{
 Invoke-Checked 'npm.cmd' @('install','--prefix',$vendor,'--no-audit','--no-fund','--no-save','--ignore-scripts','hls.js@1.7.3','dashjs@5.3.0')
 Copy-Item (Join-Path $vendor 'node_modules/hls.js/dist/hls.min.js') app/src/main/assets/hls.min.js
 Copy-Item (Join-Path $vendor 'node_modules/dashjs/dist/modern/umd/dash.all.min.js') app/src/main/assets/dash.min.js
 Invoke-Checked '.\gradlew.bat' @('--no-daemon',':quality-jvm:check',':app:lintDebug',':app:lintRelease',':app:assembleRelease')
 $apk=(Resolve-Path 'app/build/outputs/apk/release/app-release.apk').Path
 $cert=& (Join-Path $tools 'apksigner.bat') verify --print-certs $apk
 if($LASTEXITCODE -ne 0){throw 'APK signature could not be verified'}
 $m=[regex]::Matches(($cert -join [Environment]::NewLine),'(?m)^Signer #\d+ certificate SHA-256 digest:\s*([a-fA-F0-9]{64})\s*$')
 if($m.Count -ne 1 -or $m[0].Groups[1].Value.ToLowerInvariant() -ne $ExpectedSigner.ToLowerInvariant()){throw 'Signer mismatch; do not distribute'}
 $badging=& (Join-Path $tools 'aapt.exe') dump badging $apk
 if($LASTEXITCODE -ne 0 -or ($badging -match '^application-debuggable') -or !($badging -match "package: name='es.cinemazero'")){throw 'Wrong or debuggable APK'}
 [ordered]@{commit=$Commit;apk=$apk;sha256=(Get-FileHash -LiteralPath $apk -Algorithm SHA256).Hash.ToLowerInvariant();signer=$ExpectedSigner.ToLowerInvariant();productionCertified=$false;installed=$false}|ConvertTo-Json
}finally{Remove-Item -LiteralPath $vendor -Recurse -Force -ErrorAction SilentlyContinue}
