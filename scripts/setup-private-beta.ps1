# One-time owner setup. Run from a checkout of CINEMA_ZERO.
[CmdletBinding()]
param()
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$target='musin04/CINEMA-PRO-BETA'
$template=Join-Path $PSScriptRoot '..\distribution\private-beta\workflow.yml'
if(!(Test-Path -LiteralPath $template -PathType Leaf)){throw 'Missing private beta workflow template.'}
foreach($tool in @('gh','keytool')){
  if(!(Get-Command $tool -CommandType Application -ErrorAction SilentlyContinue)){throw "Install $tool before setting up the private beta."}
}
$ghExe=(Get-Command gh -CommandType Application).Source
function Invoke-Gh([string[]]$Arguments){
  $result=& $ghExe @Arguments
  if($LASTEXITCODE -ne 0){throw ('GitHub command failed: '+$Arguments[0])}
  return $result
}
function Set-GhSecret([string]$Name,[string]$Value){
  # Do not place a signing secret in process arguments, files or console output.
  $psi=New-Object System.Diagnostics.ProcessStartInfo
  $psi.FileName=$ghExe
  $psi.Arguments="secret set $Name --repo $target"
  $psi.UseShellExecute=$false
  $psi.RedirectStandardInput=$true
  $p=[System.Diagnostics.Process]::Start($psi)
  try{
    $p.StandardInput.Write($Value);$p.StandardInput.Close()
    $p.WaitForExit()
    if($p.ExitCode -ne 0){throw "Could not configure $Name"}
  }finally{$p.Dispose()}
}
$login=(Invoke-Gh @('api','user','--jq','.login')).Trim()
if($login -ne 'musin04'){throw 'Sign in with the repository owner account musin04.'}
$existing=& $ghExe repo view $target --json visibility --jq .visibility 2>$null
if($LASTEXITCODE -ne 0){
  Invoke-Gh @('repo','create',$target,'--private','--add-readme','--description','Private Cinema Pro ARM64 test builds') | Out-Null
}
if((Invoke-Gh @('repo','view',$target,'--json','visibility','--jq','.visibility')).Trim() -ne 'PRIVATE'){
  throw 'Refusing to set up beta distribution in a non-private repository.'
}
$state=Join-Path $env:LOCALAPPDATA 'CinemaProBeta\signing'
$key=Join-Path $state 'cinema-beta.p12'
$protectedPassword=Join-Path $state 'password.dpapi'
$configured=& $ghExe variable get BETA_SIGNER_SHA256 --repo $target 2>$null
if($LASTEXITCODE -ne 0){$configured=''}
$hasKey=Test-Path -LiteralPath $key -PathType Leaf
$hasPassword=Test-Path -LiteralPath $protectedPassword -PathType Leaf
if($hasKey -ne $hasPassword){throw 'Incomplete local beta signer. Restore its backup; do not generate a replacement.'}
if(!$hasKey -and $configured){throw 'Beta signer already exists in GitHub. Restore the original local signer; do not rotate it.'}
New-Item -ItemType Directory -Force -Path $state | Out-Null
$cert=Join-Path $state 'beta-public-cert.der'
try{
  if(!$hasKey){
    $random=New-Object byte[] 32
    $rng=[Security.Cryptography.RandomNumberGenerator]::Create()
    try{$rng.GetBytes($random)}finally{$rng.Dispose()}
    $password=([BitConverter]::ToString($random)).Replace('-','').ToLowerInvariant()
    $env:CINEMA_BETA_SETUP_PASSWORD=$password
    & keytool -genkeypair -keystore $key -storetype PKCS12 -alias cinema-beta -keyalg RSA -keysize 3072 -validity 3650 -dname 'CN=Cinema Pro Private Beta' -storepass:env CINEMA_BETA_SETUP_PASSWORD -keypass:env CINEMA_BETA_SETUP_PASSWORD
    if($LASTEXITCODE -ne 0){throw 'Beta key generation failed.'}
    ConvertTo-SecureString $password -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $protectedPassword -Encoding ASCII
  }else{
    $secure=(Get-Content -LiteralPath $protectedPassword -Raw).Trim() | ConvertTo-SecureString
    $credential=New-Object System.Management.Automation.PSCredential('beta',$secure)
    $password=$credential.GetNetworkCredential().Password
    $env:CINEMA_BETA_SETUP_PASSWORD=$password
  }
  & keytool -exportcert -keystore $key -alias cinema-beta -storepass:env CINEMA_BETA_SETUP_PASSWORD -file $cert
  if($LASTEXITCODE -ne 0){throw 'Could not verify local beta certificate.'}
  $fingerprint=(Get-FileHash -LiteralPath $cert -Algorithm SHA256).Hash.ToLowerInvariant()
  if($configured -and $configured.Trim().ToLowerInvariant() -ne $fingerprint){throw 'Existing beta signer mismatch. No secrets changed.'}
  Invoke-Gh @('variable','set','BETA_SIGNER_SHA256','--repo',$target,'--body',$fingerprint) | Out-Null
  Set-GhSecret 'BETA_KEYSTORE_B64' ([Convert]::ToBase64String([IO.File]::ReadAllBytes($key)))
  Set-GhSecret 'BETA_PASSWORD' $password
  # The workflow is stored only in the dedicated private repository.
  $path='repos/'+$target+'/contents/.github/workflows/private-beta.yml'
  $bytes=[IO.File]::ReadAllBytes((Resolve-Path -LiteralPath $template).Path)
  $current=& $ghExe api $path 2>$null
  if($LASTEXITCODE -eq 0){
    $file=($current -join [Environment]::NewLine)|ConvertFrom-Json
    $encoded=($file.content -replace '\s','')
    if($encoded -ne [Convert]::ToBase64String($bytes)){throw 'A different beta workflow already exists. Review it before replacing it.'}
  }else{
    $payload=Join-Path ([IO.Path]::GetTempPath()) ('cinema-beta-workflow-'+[Guid]::NewGuid().ToString('N')+'.json')
    try{
      $body=@{message='Configure private Cinema Pro beta distribution';content=[Convert]::ToBase64String($bytes)}|ConvertTo-Json -Compress
      [IO.File]::WriteAllText($payload,$body,(New-Object System.Text.UTF8Encoding($false)))
      Invoke-Gh @('api','--method','PUT',$path,'--input',$payload)|Out-Null
    }finally{Remove-Item -LiteralPath $payload -Force -ErrorAction SilentlyContinue}
  }
  Write-Host 'Private beta configured. The scheduled build checks all four source workflows.'
  Write-Host 'https://github.com/musin04/CINEMA-PRO-BETA/actions/workflows/private-beta.yml'
  Write-Host 'Direct APK once first private release succeeds:'
  Write-Host 'https://github.com/musin04/CINEMA-PRO-BETA/releases/latest/download/CINEMA-PRO-BETA-ARM64.apk'
  Write-Host 'Keep the local beta signer and its DPAPI password backup on this Windows account.'
}finally{
  Remove-Item Env:\CINEMA_BETA_SETUP_PASSWORD -ErrorAction SilentlyContinue
  Remove-Item -LiteralPath $cert -Force -ErrorAction SilentlyContinue
  $password=$null
}
