# CINEMA ZERO - reproducible local Windows build when Actions has no runner.
# Run inside a fresh checkout: powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-apk-windows.ps1
# Requires Java 17, Node/npm, Android SDK API 36 + Build Tools 36.0.0. Gradle is bootstrapped with SHA-256 verification.
[CmdletBinding()]
param([string]$OutputDirectory = (Join-Path $env:USERPROFILE 'Downloads'))
Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'
$repo = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
Push-Location $repo
try {
    $gradleConfig = Get-Content (Join-Path $repo 'app\build.gradle') -Raw
    if ($gradleConfig -notmatch "(?m)^\s*versionName\s+'(\d+\.\d+\.\d+)'") {
        throw 'No se ha podido leer versionName de app/build.gradle.'
    }
    $appVersion = $Matches[1]
    Write-Host "CINEMA ZERO $appVersion - compilacion local Android" -ForegroundColor Cyan

    foreach ($program in @('java', 'node', 'npm')) {
        if (-not (Get-Command $program -ErrorAction SilentlyContinue)) {
            throw "No se ha encontrado $program. Instala JDK 17 y Node.js antes de compilar."
        }
    }
    $javaVersion = (& java -version 2>&1 | Select-Object -First 1) -join ''
    Write-Host "Java: $javaVersion"
    if ($javaVersion -match 'version "([0-9]+)') {
        $major = [int]$Matches[1]
        if ($major -lt 17) {
            throw "La compilación requiere JDK 17 o posterior. Configura JAVA_HOME y PATH."
        }
    }

    $sdk = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) {
        $env:ANDROID_SDK_ROOT
    } else {
        Join-Path $env:LOCALAPPDATA 'Android\Sdk'
    }
    if (-not (Test-Path (Join-Path $sdk 'platforms\android-36\android.jar'))) {
        throw 'Falta Android SDK Platform 36. Android Studio > SDK Manager > Android API 36.'
    }
    if (-not (Test-Path (Join-Path $sdk 'build-tools\36.0.0\apksigner.bat'))) {
        throw 'Faltan Android Build Tools 36.0.0. Instala ese paquete desde Android Studio SDK Manager.'
    }
    $env:ANDROID_HOME = $sdk
    $env:ANDROID_SDK_ROOT = $sdk

    & node quality/verify-gradle-wrapper.cjs
    if ($LASTEXITCODE -ne 0) { throw 'El wrapper de Gradle no coincide con la versión verificada.' }

    # No CDN dependency in the final offline browser receiver.
    $vendor = Join-Path $env:TEMP "cinema-zero-offline-vendor-$appVersion"
    New-Item -ItemType Directory -Force -Path $vendor | Out-Null
    & npm install --prefix $vendor --no-audit --no-fund --no-save --ignore-scripts 'hls.js@1.7.3' 'dashjs@5.3.0'
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron obtener los decodificadores JS.' }
    $assets = Join-Path $repo 'app\src\main\assets'
    New-Item -ItemType Directory -Force -Path $assets | Out-Null
    Copy-Item (Join-Path $vendor 'node_modules\hls.js\dist\hls.min.js') (Join-Path $assets 'hls.min.js') -Force
    Copy-Item (Join-Path $vendor 'node_modules\dashjs\dist\modern\umd\dash.all.min.js') (Join-Path $assets 'dash.min.js') -Force

    Write-Host 'Compilando APKs debug ARM64, ARM32 y universal...' -ForegroundColor Cyan
    & .\gradlew.bat --no-daemon '-PcinemaAbiSplits=true' ':app:assembleDebug' --stacktrace
    if ($LASTEXITCODE -ne 0) { throw 'Error de compilacion Gradle: revisa el log anterior.' }

    $output = Join-Path $repo 'app\build\outputs\apk\debug'
    $downloads = (New-Item -ItemType Directory -Force -Path $OutputDirectory).FullName
    $apks = @{
        'app-arm64-v8a-debug.apk' = "CINEMA-ZERO-v$appVersion-arm64.apk"
        'app-armeabi-v7a-debug.apk' = "CINEMA-ZERO-v$appVersion-arm32.apk"
        'app-universal-debug.apk' = "CINEMA-ZERO-v$appVersion-universal.apk"
    }
    $apks.GetEnumerator() | ForEach-Object {
        $source = Join-Path $output $_.Key
        $dest = Join-Path $downloads $_.Value
        if (-not (Test-Path $source)) { throw "Falta el APK compilado: $source" }
        & (Join-Path $sdk 'build-tools\36.0.0\apksigner.bat') verify $source
        if ($LASTEXITCODE -ne 0) { throw "APK sin firma valida: $source" }
        Copy-Item $source $dest -Force
        Write-Host "OK: $dest" -ForegroundColor Green
        Write-Host "SHA256: $((Get-FileHash $dest -Algorithm SHA256).Hash)"
    }
    Write-Warning 'Los APK de depuracion locales pueden tener una firma distinta de la instalada. Android podria impedir actualizar sin desinstalar. NO desinstales sin guardar lo necesario.'
} finally {
    Pop-Location
}
