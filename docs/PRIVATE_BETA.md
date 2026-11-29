# Canal privado de pruebas CINEMA PRO

El repositorio de código `musin04/CINEMA_ZERO` sigue siendo público. Su CI conserva únicamente informes de verificación, nunca APK instalables de depuración. No se toca el actualizador estable ni el flujo de firma de producción.

## Activación (una vez, por el propietario)

Desde Windows, instala GitHub CLI si todavía no lo tienes, con `winget install --id GitHub.cli`. Abre PowerShell de nuevo, ejecuta `gh auth login --hostname github.com --web` y autoriza el scope workflow con `gh auth refresh --hostname github.com --scopes workflow`. Usa la cuenta musin04. JDK con keytool debe estar en PATH.

Desde la rama de auditoría actualizada ejecuta:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\setup-private-beta.ps1
```

El script crea (si falta) `musin04/CINEMA-PRO-BETA` como repositorio privado, comprueba su visibilidad, configura una clave beta independiente persistente y coloca la plantilla `distribution/private-beta/workflow.yml` en ese repositorio. La clave de producción no se solicita ni se utiliza. Los secretos van a GitHub por entrada estándar; el fichero PKCS12 permanece en el equipo, y su contraseña se guarda protegida por DPAPI de Windows. Conserva una copia segura del firmante original y una vía de recuperación de su contraseña: DPAPI está vinculada al usuario/equipo de Windows. El script no rota una clave existente.

Para lanzar el primer build, abre Actions del repositorio privado y pulsa Run workflow en **CINEMA PRO | Private ARM64 beta**. También se consulta la rama de auditoría cada hora; solo se publica un commit si los cuatro workflows de origen están verdes. Si se suceden varios commits antes de la siguiente ejecución, se procesa la punta actual, no todas las versiones intermedias. Los horarios de GitHub no son exactos y dependen de disponibilidad y cuota de minutos del repositorio privado.

Una vez que exista una release privada, la descarga directa será:

https://github.com/musin04/CINEMA-PRO-BETA/releases/latest/download/CINEMA-PRO-BETA-ARM64.apk

Es necesario iniciar sesión en GitHub con una cuenta autorizada. No hacer público el repositorio beta ni invitar a terceros no autorizados: cambiar su visibilidad posteriormente podría exponer releases ya publicadas. El workflow se niega a operar si el repositorio no es privado. Cada publicación lleva una etiqueta vinculada al SHA de origen, checksum, huella de firma y procedencia. No se sobrescribe una release anterior. El archivo interno de transferencia de Actions caduca al día; el APK descargable es un asset directo de la release privada, no ZIP.

## Compatibilidad y alcance

- ARM64 debug, identificador `es.cinemazero`, versión de aplicación original. No es una release oficial.
- Una clave beta persistente permite actualizar betas sucesivas con el mismo firmante y versionCode permitido por Android. Una instalación con otra firma (debug antigua u oficial) no puede actualizarse directamente: no desinstales sin respaldar los datos.
- La firma y publicación se realizan en un job separado sin ejecutar código de la aplicación con permisos de escritura ni con acceso a la clave beta. El job de compilación solo tiene permisos de lectura.
- El canal oficial sigue requiriendo su firma propia y validación de release. No se cambia `.github/workflows/sign-release.yml` ni los workflows públicos que bloquean publicación debug.
- La primera publicación queda pendiente de la configuración por el propietario y del resultado real del workflow privado. No se afirma que el enlace ya funcione.
