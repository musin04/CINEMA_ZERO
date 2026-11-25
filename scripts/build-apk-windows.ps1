# CINEMA ZERO - reproducible local Windows build when Actions has no runner.
# Run inside a fresh checkout: powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-apk-windows.ps1
# Requires Java 17, Node/npm, Android SDK API 36 + Build Tools 36.0.0. Gradle is bootstrapped with SHA-256 verification.
[CmdletBinding()]
param()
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

    foreach ($program in @('java', 'npm')) {
        if (-not (Get-Command $program -ErrorAction SilentlyContinue)) {
            throw "No se ha encontrado $program. Instala JDK 17 y Node.js antes de compilar."
        }
    }
    $javaVersion = (& java -version 2>&1 | Select-Object -First 1) -join ''
    Write-Host "Java: $javaVersion"
    if ($javaVersion -match 'version "([0-9]+)') {
        $major = [int]$Matches[1]
        if ($major -lt 17 -or $major -gt 24) {
            throw "Java $major no es compatible con Gradle 8.14.3. Configura JAVA_HOME y PATH para JDK 17 o 21."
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

    # No CDN dependency in the final offline browser receiver.
    $vendor = Join-Path $env:TEMP "cinema-zero-offline-vendor-$appVersion"
    New-Item -ItemType Directory -Force -Path $vendor | Out-Null
    & npm install --prefix $vendor --no-audit --no-fund --no-save --ignore-scripts 'hls.js@1.7.3' 'dashjs@5.3.0'
    if ($LASTEXITCODE -ne 0) { throw 'No se pudieron obtener los decodificadores JS.' }
    $assets = Join-Path $repo 'app\src\main\assets'
    New-Item -ItemType Directory -Force -Path $assets | Out-Null
    Copy-Item (Join-Path $vendor 'node_modules\hls.js\dist\hls.min.js') (Join-Path $assets 'hls.min.js') -Force
    Copy-Item (Join-Path $vendor 'node_modules\dashjs\dist\modern\umd\dash.all.min.js') (Join-Path $assets 'dash.min.js') -Force

    # Always use an exact verified Gradle version, not a random global Gradle 9.
    # Android Gradle Plugin 8.10.1 requires Gradle 8.11.1 or newer.
    # The official ZIP is checked against its independently downloaded SHA-256.
    $version = '8.14.3'
        $cache = Join-Path $env:LOCALAPPDATA 'cinema-zero-build-tools'
        $unpacked = Join-Path $cache "gradle-$version"
        $gradle = Join-Path $unpacked 'bin\gradle.bat'
        if (-not (Test-Path $gradle)) {
            New-Item -ItemType Directory -Force -Path $cache | Out-Null
            $zip = Join-Path $cache "gradle-$version-bin.zip"
            $hashFile = "$zip.sha256"
            Invoke-WebRequest -Uri "https://services.gradle.org/distributions/gradle-$version-bin.zip" -OutFile $zip
            Invoke-WebRequest -Uri "https://services.gradle.org/distributions/gradle-$version-bin.zip.sha256" -OutFile $hashFile
            $expected = (Get-Content $hashFile -Raw).Trim().Split(' ')[0].ToUpperInvariant()
            $actual = (Get-FileHash $zip -Algorithm SHA256).Hash.ToUpperInvariant()
            if ($actual -ne $expected) { Remove-Item $zip -Force; throw 'Checksum SHA-256 de Gradle incorrecta.' }
            Expand-Archive $zip -DestinationPath $cache -Force
        }

    Write-Host 'Compilando APKs debug ARM64, ARM32 y universal...' -ForegroundColor Cyan
    & $gradle --no-daemon '-PcinemaAbiSplits=true' ':app:assembleDebug' --stacktrace
    if ($LASTEXITCODE -ne 0) { throw 'Error de compilacion Gradle: revisa el log anterior.' }

    $output = Join-Path $repo 'app\build\outputs\apk\debug'
    $downloads = Join-Path $env:USERPROFILE 'Downloads'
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
