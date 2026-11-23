# CINEMA ZERO 3.2.7 — Auditoría forense de cierres y continuidad
**Fecha:** 22 de noviembre de 2026  
**Rama:** `fix/forensic-lifecycle-20261122`  
**Prioridad:** impedir el cierre de proceso al volver de Chrome, entrar en **Salas → Gestionar sala**, comenzar o detener **Compartir pantalla**, y recuperar la sala.

## Alcance y separación de evidencias

Se revisaron los flujos de Android de `MainActivity`, `RemoteControlActivity`, `ShareService`, `LiveRtcHost`, `RemoteLiveBridge`, `TvRoomActivity`, `NativePlayerActivity`, el servidor HTTP y la política de acceso del anfitrión. Los cambios de esta revisión mantienen el diseño existente y las funciones de invitaciones, PIN, reproductor, Cast, WebRTC y acceso remoto.

**Confirmado por inspección de código:** existían carreras de cierre, posibles envíos a ejecutores apagados y liberaciones incompletas de recursos.  
**No confirmado sin logcat:** cuál de esas rutas provocó exactamente el aviso del dispositivo **«CINEMA ZERO NEXUS sigue sin funcionar»**.  
**No probado en Android real:** comportamiento de WebRTC/EGL, MediaProjection, certificados de instalación, reconexión PC/móvil y APK final.

## Hallazgos corregidos

| Prioridad | Archivo | Hallazgo verificable | Corrección |
|---|---|---|---|
| Alta | `ShareService.java` | `onDestroy()` ejecutaba `stopEngineOnly()` en el hilo principal y después `tasks.shutdownNow()`, cancelando posibles tareas pendientes para liberar captura nativa | Apagado serializado por ejecutor, `shutdown()` ordenado y emergencia fuera del hilo principal |
| Alta | `LiveRtcHost.java` | Respuestas SDP/WebRTC asíncronas continuaban con `createAnswer` o `setLocalDescription` tras abandonar un espectador o cerrar la sesión | Validaciones del peer actual bajo el mismo bloqueo y descarte de callbacks obsoletos |
| Alta | `LiveRtcHost.java` | Fallo inicializando una pista podía dejar un peer parcialmente registrado, consumiendo un slot de espectador | Liberación del peer y error controlado |
| Alta | `LiveRtcHost.java` | Si fallaba la liberación de un objeto nativo, la liberación de las otras pistas y EGL podía interrumpirse | Liberación independiente y registro por recurso |
| Alta | `RemoteLiveBridge.java` | Colecciones `HashSet/HashMap` compartidas entre señalización y cierre sin sincronización; riesgo de `ConcurrentModificationException` | Colecciones concurrentes y descarte de eventos después de `close()` |
| Alta | `RemoteLiveBridge.java` | Detener acceso remoto podía liberar peers de WebRTC en el hilo principal | Limpieza en hilo daemon independiente |
| Alta | `OwnerControlRoute.java` | Si el servidor propio desaparecía, el mando podía enviar encabezados de anfitrión a una IP LAN antigua | Falla de forma cerrada; solo `127.0.0.1` cuando la sala propia está sirviendo |
| Media | `RemoteControlActivity.java` | Comandos de reproducción, Cast y envío a TV podían intentar `network.execute()` tras `onDestroy()` | Envío seguro con protección de `RejectedExecutionException` |
| Media | `RemoteControlActivity.java` | `cookie` y `endpoint` accedidos desde hilo UI y red sin publicación explícita | Visibilidad `volatile` |
| Media | `RemoteControlActivity.java` | Un callback de Cast pendiente o un mando reutilizado podía actuar sobre otra Activity/sala | Revalidación de estado y cancelación de polling al cambiar de sala |
| Media | `MainActivity.java` | Carga demo/importación podía publicar datos de un archivo incompleto o modificar UI destruida | Cancelación cooperativa, publicación solo en UI y borrado de copia cancelada |
| Media | `TvRoomActivity.java` | Tareas de conexión, polling y control podían entrar a un ejecutor detenido | Protección de envío, reset de `synchronizing` y descarte de respuestas atrasadas |
| Media | `NativePlayerActivity.java` | Selección de subtítulos podía encolar trabajo tras destruir reproductor o escribir sobre UI antigua | Protección de ejecutor y `isDestroyed()` |
| Media | `RoomHttpServer.java` | Tras fallar el socket de escucha, el bucle de `accept()` podía girar indefinidamente consumiendo CPU | Marcar sala no disponible, cerrar socket y salir del bucle |

## Protecciones de versiones anteriores retenidas

- **Gestionar sala** abre pantalla Android nativa, nunca Chrome.
- El mando del anfitrión utiliza loopback; las invitaciones de invitados siguen utilizando la IP Wi‑Fi/hotspot, PIN y comprobación LAN.
- Navegación con `SINGLE_TOP`, sesiones nuevas recrean el mando y se cancelan acciones de navegador atrasadas.
- Chromecast opcional y tema AppCompat restringido al mando.
- Recuperación del servicio con límite de reintentos; la autorización de captura MediaProjection **nunca se reutiliza** tras morir el proceso.
- Diagnóstico Java privado sin guardar contenido multimedia ni claves de sala.

## Verificaciones realizadas

Se ejecutaron en un entorno JavaScript de evaluación con el contenido real recuperado de GitHub y una implementación en memoria de lectura de archivos y aserciones los contratos siguientes:

- `owner-remote-crash-contract.test.cjs`
- `owner-control-loopback-contract.test.cjs`
- `forensic-lifecycle-contract.test.cjs`
- `apk-distribution.test.cjs`
- `live-lifecycle-contract.test.cjs`
- `beginner-flow-contract.test.cjs`
- `live-receiver-contract.test.cjs`
- `one-tap-contract.test.cjs`
- `playback-controls-contract.test.cjs`
- `room-resilience-contract.test.cjs`

**Resultado:** las aserciones ejecutadas pasaron. Se revisó el equilibrio léxico de delimitadores y cadenas en nueve archivos Java modificados, sin fallos detectados. Esto **no equivale** a ejecutar Gradle, JUnit ni Android instrumentado.

## Bloqueo actual de compilación

GitHub Actions continúa fallando antes de ejecutar un solo paso (`runner_id=0`, `steps=[]`). No se debe etiquetar ni publicar esta candidata como APK probada. El flujo de Release depende de que la CI finalice correctamente.

Compilación local desde Windows, con JDK/SDK/Node instalados:

```powershell
git fetch origin
git switch fix/forensic-lifecycle-20261122
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\build-apk-windows.ps1
```

Captura reproducible del problema Android, sin root:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\scripts\capture-crash-windows.ps1
```

Comprobar y redactar cualquier dato privado antes de compartir el log. La firma de depuración local puede diferir del APK instalado; **no desinstalar sin guardar lo que se necesite**.

## Matriz mínima antes de publicar

1. App recién abierta: **Ver juntos → Compartir pantalla → aceptar MediaProjection → Salas → Gestionar sala**, repetido diez veces sin cierre ni Chrome inesperado.
2. Salir a Chrome y volver por Recientes, botón Atrás y notificación; un único mando, un único servidor y sin reabrir vínculos atrasados.
3. Detener LIVE, volver a compartir, girar vertical/horizontal, bloquear/desbloquear pantalla y retirar el permiso del sistema; recuperación explícita sin token antiguo.
4. Invitado Android y navegador PC en misma Wi‑Fi: abrir, refrescar, unirse tarde, jugar/pausar, control opcional y reautenticación después de recuperar sala.
5. Desconectar Wi‑Fi y activar hotspot: conexión de anfitrión local segura; renovar invitación para otros; sin «Connection refused» silencioso.
6. Entrar/salir 10 veces del mando, Cast opcional, TV y tablet; no ANR ni bloqueo de UI.
7. Forzar muerte de servicio/proceso desde `adb`, regresar; presupuestos de reintento limitados, sala recuperable sin capturar pantalla automáticamente.
8. APK ARM64 firmada, actualización compatible, comprobación hash SHA256 y ninguna excepción `FATAL EXCEPTION` ni `Fatal signal` en pruebas físicas.

**Conclusión:** correcciones concretas completadas en rama, pero cierre final de incidencia y publicación condicionados a compilación Android y pruebas de ejecución.

## Ampliación forense: arranque temprano, mando roto y comandos fuera de orden

Se comprobó una ruta adicional especialmente importante para «Gestionar sala»: `RemoteControlActivity.super.onCreate()` podía fallar antes de la instalación del diagnóstico. Ahora `CinemaApplication` se declara en AndroidManifest y llama a `CrashDiagnostics.install(this)` durante el inicio del proceso, antes de cualquier Activity o Service. El registro conserva solo las clases/métodos/líneas y el tipo de excepción, sin copiar argumentos, PIN ni secretos.

Se corrigió además el caso en que la construcción del mando produce una pantalla de error recuperable (`uiReady=false`) y luego `onResume()` volvía a marcar la Activity activa. Ahora `active` requiere `uiReady`, y la actualización del estado, el sistema Cast y los comandos del usuario no se reactivan sobre vistas potencialmente no inicializadas. Se incorporó cobertura a `tests/startup-guard-contract.test.cjs` y se registró en GitHub Actions.

La creación o recuperación de salas también se protegió frente a `RejectedExecutionException` durante el apagado del ejecutor del servicio. MediaProjection puede enviar su callback de detención después de `onDestroy()`; en tal caso se ejecuta la limpieza de LIVE fuera del hilo principal aunque el ejecutor serial esté apagado.

Se eliminó una dependencia de arranque no imprescindible: un APK construido directamente sin `hls.min.js` no debe abortar la creación de salas MP4 o LIVE. En ese caso el soporte HLS específico del navegador queda limitado, pero la sala sigue operativa. El callback `onIceConnectionChange` de un espectador ya eliminado también se descarta.

### Validación de esta ampliación
- `tests/startup-guard-contract.test.cjs`: PASS, ejecutado sobre el contenido de la rama.
- `tests/forensic-lifecycle-contract.test.cjs`: PASS tras actualizar su contrato a la condición reforzada `!uiReady`.
- GitHub Actions: sigue pendiente un runner que ejecute el pipeline. **Estas comprobaciones no prueban la compilación Android ni sustituyen el logcat de un dispositivo real**.
