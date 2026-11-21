# CINEMA ZERO NEXUS 1.4.0 — Ingeniería, cambios y pruebas

**Base de cambios:** `CINEMA ZERO 1.3.0` · `es.cinemazero` · `minSdk 26` · `targetSdk 36` · `versionCode 14`.

## Lo implementado realmente

| Subsistema | Cambios en el código | Alcance verificable |
|---|---|---|
| Source Engine | Se distinguen formato/contenedor de códecs; MKV, MPEG-TS y DASH se incorporan a la cola, receptor TV Media3 y flujos del anfitrión | El soporte de decodificación depende del hardware y pistas |
| DASH VOD LAN | `DashRelay` rehace MPD estáticos no cifrados, firma las bases de segmentos con HMAC usando un secreto aleatorio **distinto** del token público de la sala y versión de fuente; DASH.js se empaqueta localmente y se sirve por sesión PIN; el televisor usa Media3 | Solo MPD estáticos con `BaseURL` de directorio, sin DRM ni referencias externas |
| Importación Android | `ACTION_SEND` texto/vídeo, `ACTION_VIEW`, `content://`, `file://`, URL HTTPS compatibles; consulta nombre/MIME, copia cancelable con límite 1,5 GB y reserva de almacenamiento | No modifica archivos de origen y no obtiene permisos globales de almacenamiento |
| Inspección de medios | `MediaExtractor` detecta pistas MIME de vídeo/audio, ancho, alto y FPS cuando el contenedor expone los metadatos | Inspección real, no garantía de que el receptor pueda decodificar |
| Capacidades | Web: `canPlayType` MP4/WebM y MSE/HLS; Android TV se anuncia como Media3 `probe`. Se comparten como indicadores de compatibilidad en la lista de participantes | **Hints, no negociación/transcodificación automática funcional** |
| Expulsión | Control visible solo para el anfitrión, revoca cookie de invitado, cierra WebSocket y pares LIVE y suspende la dirección LAN durante diez minutos | No es bloqueo permanente si el invitado cambia de IP o ya conoce otro enlace/PIN |
| Sincronía | IDs de comando `commandId` y caché acotada (256) en servidor para evitar reejecución por reintentos; se conserva WebSocket con respaldo HTTP, cola y revisión/epoch | No garantiza sincronía de milisegundos en hardware |
| Interfaz NEXUS | Tema oscuro de alto contraste, nueva marca y jerarquías, tarjetas y controles mejorados, mejor responsive, modo TV intacto | Diseños CSS/Android integrados; faltan pruebas visuales en hardware |
| Diagnóstico | Indica capacidades, memoria JS solo si existe `performance.memory`, fuente/error, WebSocket, WebRTC, búfer, FPS cuando se mide, consejos para resolver fallos | Los valores no observables muestran «—» |
| Seguridad | URL HTTPS verificada antes de importar/añadir; rechazo de hosts locales/privados; controles de origen y PIN; MPD sin DTD ni entidades externas; HMAC para segmentos DASH y firma ligada a `sourceEpoch` | La red LAN sigue en HTTP sin TLS; riesgo de Wi-Fi hostil y rebinding DNS |
| Release | Nueva variante no depurable **sin firma** por defecto; firma opcional exclusivamente mediante los secretos del propietario y workflow manual protegido | La publicación automática de GitHub Releases continúa entregando la APK **debug** |

## Compatibilidad por fuente

| Fuente | Android anfitrión (Media3 preview) | Android TV Media3 | Navegador invitado |
|---|---|---|---|
| MP4 | Según códecs | Según códecs | HTML5, según códecs |
| WebM | Según códecs | Según códecs | HTML5, según códecs |
| MKV | Media3 si admite pistas | Media3 si admite pistas | No se garantiza; muestra alternativa Media3 |
| MPEG-TS | Media3 si admite pistas | Media3 si admite pistas | No se garantiza; muestra alternativa Media3 |
| HLS .m3u8 | Media3 | Media3, relay LAN | Native HLS o HLS.js (sin DRM) |
| MPEG-DASH .mpd | Media3 | Media3, relay LAN | DASH.js para VOD MPD estático sin DRM y navegador con MSE |
| YouTube | IFrame oficial en sala web | No integrado en receptor nativo TV | Reproductor YouTube IFrame oficial |
| LIVE SHARE | Captura pantalla con consentimiento | No integrado en receptor nativo TV | WebRTC LAN, micrófono opcional |

No se remultiplexa ni transcodifica automáticamente ningún MKV/TS. Esto evita gastar batería y almacenamiento sin pedir permiso, pero significa que algunos invitados necesitarán un archivo alternativo MP4/H.264/AAC o un receptor Media3 compatible.

## Live Share 2.0: estado honesto

La base de 1.2 se mantiene: `MediaProjection` requiere consentimiento Android, sesión WebRTC local con máximo 4 receptores, perfiles hasta 1080p/30fps/3,5 Mbps, opción de micrófono y estadísticas obtenidas mediante WebRTC. El límite de bitrate es solicitado al emisor y WebRTC puede modular la tasa por congestión, **no es una medición ni una garantía de calidad**.

**Sin implementar:** inyección de PCM capturado con `AudioPlaybackCapture` en el emisor WebRTC, selección efectiva de audio interno, servicio remoto STUN/TURN/señalización HTTPS para redes diferentes, recepción WebRTC nativa Android TV y pruebas físicas de compatibilidad. Ninguna de esas opciones debe aparecer como activa o lista.

Android excluye contenido `FLAG_SECURE` y restringe captura de audio por políticas de la app de origen; no se intentan eludir estas medidas.

## Seguridad / límites relevantes

- El anfitrión comparte una URL de 160 bits y PIN de seis cifras; la sala se anuncia por mDNS solo cuando lo autoriza 5 minutos.
- HTTP de la sala se usa en una **Wi-Fi de confianza**; no se publica Internet ni HTTPS externo sin infraestructura/credenciales reales.
- Se rechazan destinos HTTPS privados detectables antes de abrir y también se comprueba DNS durante la conexión. DNS rebinding entre validación y conexión sigue siendo un riesgo residual; **no** exponer como proxy público.
- MPD DASH: sin DRM ni MPD dinámicos; los segmentos firmados están restringidos al directorio HTTPS firmado y a la época de fuente. No se constituye un sandbox global de archivos del CDN.
- No hay autenticación de cuentas ni expulsión permanente: el anfitrión puede expulsar una sesión y aplicar bloqueo temporal de diez minutos a su dirección LAN; un cambio de IP permite nuevo acceso si conserva PIN.
- El PIN de invitado y enlaces deben compartirse solo con personas autorizadas. Si alguien conoce el PIN puede acceder mientras la sala exista.
- La importación no necesita permisos de lectura globales: usa las concesiones temporales de URI de Android. Si la concesión caduca, informa de error.

## APK Release firmada por el propietario

La variante de CI `assembleRelease` es **no depurable y no instalable sin firma**. Para una APK Release instalable, el propietario debe configurar los siguientes secretos en el entorno protegido de GitHub `production-signing`:

- `NEXUS_KEYSTORE_B64` — keystore existente codificado base64 (no subir al repositorio).
- `NEXUS_KEYSTORE_PASSWORD`, `NEXUS_KEY_ALIAS`, `NEXUS_KEY_PASSWORD`.

Después ejecuta manualmente `CINEMA ZERO NEXUS | Firma Release del propietario` desde Actions. El workflow ejecuta `apksigner verify` y sube el APK a un artefacto de acciones **sin publicarlo automáticamente**. Verifica previamente la identidad de firma para mantener actualizaciones compatibles; nunca reemplaces la clave de producción accidentalmente.

El workflow principal conserva `assembleDebug` para pruebas y la publicación directa de un APK de desarrollo en GitHub Releases, por separado de la producción.

## Pruebas automatizadas y físicas

**La CI incluye:** JVM core para colas, reloj, WebSocket, PIN, SSRF, HLS, signed DASH y fuente expirada, `DashRelayTest`, `DashHttpTest`, `NexusSyncTest`; pruebas Node del reproductor web, Live Share simulado y contrato multi-dispositivo; instalación de librerías web sin servidor de terceros, compilación Android debug y release unsigned. Los resultados efectivos (PASS/FAIL) están en GitHub Actions, no se infieren de esta documentación.

**Faltan dispositivos físicos:** dos móviles con Wi-Fi/hotspot real; un Android TV y mando; MP4 con H.264/AAC; WebM VP8/VP9; Matroska compatible e incompatible; MPEG-TS; MPD estático con pistas reales; servicios protegidos de DRM deben rechazarse; probar buffer/reanudación, WebRTC real, audio micro, giro de pantalla, pérdida de señal, ahorro de batería, 4 usuarios y errores. Las pruebas simuladas no demuestran reproducción real.

## Instalación

1. Desde la pestaña **Releases** del repositorio, descarga la versión verificable `CINEMA-ZERO-v1.4.0.apk` cuando exista (no anticipar su publicación).
2. Verifica SHA256 con el `SHA256SUMS.txt` adjunto a la misma Release.
3. Instala en Android 8.0+ y crea una sala. Para TV, abre CINEMA ZERO en su lanzador e introduce PIN.
4. Si falla con «No se ha instalado la aplicación», puede deberse a la firma de depuración variable. Desinstalar la anterior puede eliminar datos locales; guarda cualquier ajuste necesario primero.
5. Usa el **modo técnico** de la sala para explicar problemas; mantén los permisos y controles actuales.

## Documentos anteriores conservados

- [Media3](MEDIA3_0_9.md)
- [LIVE SHARE 1.2](LIVE_SHARE_1_2.md)
- [Multidispositivo 1.3](MULTIDEVICE_1_3.md)
