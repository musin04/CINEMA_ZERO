# CINEMA ZERO - publicador de repositorio privado + APK en GitHub Actions
# Ejecuta dentro de la carpeta CINEMA_ZERO en PowerShell 5.1 o posterior.
$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

function Get-Executable([string]$name, [string[]]$locations) {
    $command = Get-Command $name -ErrorAction SilentlyContinue
    if ($command) { return $command.Source }
    foreach ($path in $locations) { if (Test-Path -LiteralPath $path) { return $path } }
    return $null
}

# Ejecuta comandos de GitHub CLI sin que PowerShell 5.1 detenga la ejecucion
# cuando GitHub responda con un 404 esperado o cuando aun no haya sesion.
function Invoke-GhChecked([string[]]$GhArgs) {
    $stdoutFile = [System.IO.Path]::GetTempFileName()
    $stderrFile = [System.IO.Path]::GetTempFileName()
    try {
        $proc = Start-Process -FilePath $gh -ArgumentList $GhArgs -Wait -NoNewWindow -PassThru `
            -RedirectStandardOutput $stdoutFile -RedirectStandardError $stderrFile
        $out = [System.IO.File]::ReadAllText($stdoutFile)
        $err = [System.IO.File]::ReadAllText($stderrFile)
        return [pscustomobject]@{ ExitCode = $proc.ExitCode; StdOut = $out; StdErr = $err }
    } finally {
        Remove-Item -LiteralPath $stdoutFile -ErrorAction SilentlyContinue
        Remove-Item -LiteralPath $stderrFile -ErrorAction SilentlyContinue
    }
}

$repoName = 'CINEMA_ZERO'
if (-not (Test-Path -LiteralPath 'settings.gradle') -or -not (Test-Path -LiteralPath '.github/workflows/apk.yml')) {
    throw 'Ejecuta este script desde la carpeta CINEMA_ZERO del proyecto.'
}
$git = Get-Executable 'git' @(
    "$env:ProgramFiles\Git\cmd\git.exe",
    "$env:ProgramFiles\Git\bin\git.exe"
)
if (-not $git) { throw 'Git no encontrado. Instala Git for Windows: https://git-scm.com/download/win' }

$gh = Get-Executable 'gh' @(
    "$env:ProgramFiles\GitHub CLI\gh.exe",
    "$env:LOCALAPPDATA\Programs\GitHub CLI\gh.exe"
)
if (-not $gh) {
    Write-Host 'GitHub CLI no esta instalado. Intentando instalarlo con winget...' -ForegroundColor Yellow
    $winget = Get-Executable 'winget' @()
    if (-not $winget) { throw 'Instala GitHub CLI desde https://cli.github.com/ y ejecuta de nuevo el script.' }
    & $winget install --id GitHub.cli --exact --source winget --accept-package-agreements --accept-source-agreements
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo instalar GitHub CLI.' }
    $gh = Get-Executable 'gh' @(
        "$env:ProgramFiles\GitHub CLI\gh.exe",
        "$env:LOCALAPPDATA\Programs\GitHub CLI\gh.exe"
    )
    if (-not $gh) { throw 'GitHub CLI se ha instalado; cierra y abre PowerShell y ejecuta el script de nuevo.' }
}

$authCheck = Invoke-GhChecked @('auth', 'status')
if ($authCheck.ExitCode -ne 0) {
    Write-Host 'Inicia sesion en GitHub en el navegador (no necesitas copiar tokens al script).' -ForegroundColor Cyan
    & $gh auth login --web --git-protocol https
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo iniciar sesion en GitHub.' }
}

$owner = (& $gh api user --jq '.login').Trim()
if ($LASTEXITCODE -ne 0 -or -not $owner) { throw 'No se pudo confirmar la cuenta GitHub.' }
Write-Host "Cuenta: $owner" -ForegroundColor Cyan
$full = "$owner/$repoName"

$repoCheck = Invoke-GhChecked @('api', "repos/$full")
if ($repoCheck.ExitCode -eq 0) {
    throw "Ya existe $full. Este script no modificara un repositorio existente; revisalo antes de publicar."
}
if ($repoCheck.StdErr -notmatch '(?i)(HTTP 404|Not Found)') {
    throw "GitHub no ha podido comprobar si existe $full. Detalle: $($repoCheck.StdErr.Trim())"
}
Write-Host "Repositorio $full no existe; se creara privado." -ForegroundColor Cyan

if (-not (Test-Path -LiteralPath '.git')) {
    & $git init -b main
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo inicializar Git.' }
}
& $git add --all
if ($LASTEXITCODE -ne 0) { throw 'No se pudieron preparar los archivos.' }
& $git diff --cached --quiet
if ($LASTEXITCODE -eq 1) {
    & $git -c user.name='CINEMA ZERO' -c user.email='cinema-zero@users.noreply.github.com' commit -m 'feat: initial CINEMA ZERO Android MVP'
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo crear el commit.' }
}
& $gh repo create $repoName --private --source . --remote origin --push
if ($LASTEXITCODE -ne 0) { throw 'Fallo al crear o publicar el repositorio. Comprueba el resultado en GitHub antes de repetir.' }
Write-Host "Repositorio publicado: https://github.com/$full" -ForegroundColor Green
Write-Host "Compilacion de APK: https://github.com/$full/actions" -ForegroundColor Green
Write-Host 'GitHub Actions compilara la APK; abre la ultima ejecucion y descarga el artefacto CINEMA-ZERO-APK.'
Write-Host 'Para dar acceso a ChatGPT al nuevo repositorio, ajusta la instalacion de GitHub en https://github.com/settings/installations' -ForegroundColor Yellow
