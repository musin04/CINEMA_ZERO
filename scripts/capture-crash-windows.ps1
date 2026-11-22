# CINEMA ZERO: captures only Android's dedicated crash buffer after reproducing the problem.
# Example: powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\capture-crash-windows.ps1
[CmdletBinding()]
param()
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
if (-not (Get-Command adb -ErrorAction SilentlyContinue)) {
    throw 'ADB no esta disponible. Instala Android Platform Tools y activa depuracion USB en el movil.'
}
$devices = & adb devices
$authorized = @($devices | Where-Object { $_ -match '^[A-Za-z0-9_.:-]+\s+device$' })
if ($authorized.Count -ne 1) {
    Write-Host ($devices -join [Environment]::NewLine)
    throw 'Conecta un solo movil, autorizalo en la pantalla y comprueba adb devices.'
}
& adb logcat -b crash -c
if ($LASTEXITCODE -ne 0) { throw 'No se pudo limpiar el buffer de cierres anterior.' }
Write-Host '1. Abre CINEMA ZERO -> Ver juntos -> Compartir pantalla -> Salas -> Gestionar sala.'
Write-Host '2. Reproduce el cierre y vuelve aqui.'
$null = Read-Host 'Pulsa Enter despues de reproducir el problema'
$logs = & adb logcat -b crash -d -v threadtime
if ($LASTEXITCODE -ne 0) { throw 'No se pudo leer el buffer de cierres de Android.' }
$stamp=Get-Date -Format 'yyyyMMdd-HHmmss'
$path=Join-Path (Join-Path $env:USERPROFILE 'Downloads') "CINEMA-crash-$stamp.txt"
@(
    'CINEMA ZERO - Android crash buffer'
    'Revision local: revisa el contenido por si hay datos personales antes de compartir.'
    '---'
) + @($logs) | Set-Content -Path $path -Encoding UTF8
Write-Host "Captura guardada en $path" -ForegroundColor Green
Write-Host 'Si el archivo no contiene FATAL EXCEPTION o es vacio, prueba una captura completa de logcat y filtrala localmente antes de enviarla.'
