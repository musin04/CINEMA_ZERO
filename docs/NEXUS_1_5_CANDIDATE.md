# CINEMA ZERO — Iteración 1.5 (candidata en PR #15)

Esta iteración amplía 1.4.0 sin eliminar la cola, el servidor LAN, el PIN, los subtítulos, los relays HLS/DASH ni Media3. **No es una garantía de funcionamiento en hardware.**

## Código incorporado

1. **Corrección mDNS/Android TV:** `ShareService.hideTvRoom()` ahora cancela el temporizador y cierra realmente `RoomAdvertiser`. Se eliminó la llamada recursiva que podía desbordar la pila.
2. **Adaptación de fuentes locales MKV/MPEG-TS:** al iniciar una sala desde estos contenedores, se propone la exportación automática vía `androidx.media3:media3-transformer` a MP4/H.264/AAC. Media3 puede remultiplexar pistas compatibles sin codificarlas o transcodificar si lo exige el destino. Hay un botón de conversión manual para otras fuentes importadas, validación con `MediaExtractor`, límite de 1,5 GB de salida, reserva de espacio, cancelación y conservación del original. Solo se inicia desde la interfaz Android del anfitrión, no desde URLs remotas ni solicitudes HTTP de invitados.
3. **Audio interno experimental para LIVE SHARE:** Android 10+ `AudioPlaybackCaptureConfiguration` sobre **la misma** `MediaProjection` autorizada para el vídeo, con usos `USAGE_MEDIA` y `USAGE_GAME`. Se solicita permiso `RECORD_AUDIO`, y se ofrece una elección excluyente entre micrófono y audio interno, por defecto apagado. Se transmiten muestras PCM16 mono/48 kHz mediante un canal de datos WebRTC SCTP/DTLS etiquetado `cz-internal-pcm`, sin escritura a disco. El receptor las reproduce con `AudioContext` tras un gesto del usuario. Los buffers de salida están acotados y los bloques atrasados se descartan; **no se garantiza la latencia ni la sincronización labial**. **No es una pista de audio RTP**.
4. **Recepción YouTube/LIVE en Android TV por WebView embebido:** reutiliza `watch.html` con PIN en el fragmento local, IFrame oficial de YouTube y recepción WebRTC del navegador del dispositivo, con botón visible en el menú TV, navegación con mando e impedimento de redirecciones de página a dominios externos. El WebView no solicita cámara ni micrófono. Las fuentes MP4, WebM, MKV, TS, DASH y HLS permanecen en el reproductor nativo Media3. **El receptor YouTube/LIVE no está implementado como motor completamente nativo y puede fallar si el WebView del televisor no permite las APIs necesarias.**

## Protección y permisos

- El audio interno solo alcanza a aplicaciones que Android y la aplicación de origen **permiten** capturar. No se capturan apps protegidas ni se evade DRM o `FLAG_SECURE`.
- El audio interno se detiene al cerrar LIVE, revocar MediaProjection o detener el servicio.
- La emisión interna es voluntaria: sin consentimiento Android/permiso de audio sigue funcionando el vídeo o se notifica el error.
- El PIN del receptor TV viaja en el fragmento de la URL de la sala, no en la query HTTP. El WebView bloquea las navegaciones principales fuera de la sala LAN, pero contiene contenido de terceros de YouTube como en la versión web.
- El transporte de la sala y señalización WebRTC sigue en HTTP LAN; usar solo en red de confianza.

## Sin resolver aún (no afirmar completado)

- **TURN/STUN remoto operativo:** requiere una instancia TURN alcanzable, credenciales efímeras, señalización HTTPS pública, verificación de acceso de las salas y operación/monitorización externa. No se han aportado hosts ni secretos ni autorizado costes. **No hay infraestructura TURN operativa ni enlaces inter-red funcionales**. El actual WebRTC es LAN con ICE locales.
- **Pruebas físicas:** no se ha conectado ningún móvil ni Android TV al entorno de ejecución; faltan pruebas de OEM/WebView, mandos, pantalla/micrófono, audio de apps que autorizan captura y separación de redes.
- **Audio WebRTC RTP nativo y sincronía A/V:** el camino PCM/DataChannel es una solución experimental; se necesita medición de jitter, pérdida y deriva.
- **Compatibilidad universal:** Media3 Transformer puede rechazar archivos/códecs no soportados, la salida H.264/AAC puede necesitar mucho tiempo y batería y los navegadores/TV no aseguran decodificación.

## Lista de pruebas físicas necesarias

- Dos móviles Android (uno Android 10+), misma Wi-Fi; PIN de invitado y control de anfitrión.
- Importar MKV H.264/AAC y MKV HEVC/AC3 o TS; confirmar remux/transcodificación, peso, cancelación y reproducción MP4 resultante en Chrome.
- Android 10+ con audio de una app que autoriza AudioPlaybackCapture; probar VIDEO, audio mono, volumen, 4 espectadores, parar desde notificación y revocar MediaProjection.
- App que prohíbe captura: audio interno debe estar silenciado; nunca intentar superar la protección.
- Android TV físico: lanzar desde launcher, mDNS 5 minutos, mando D-pad, Media3 para archivos y WebView oficial para YouTube/Live. Confirmar si WebRTC existe en WebView y si la reproducción requiere clic.
- Pruebas Wi-Fi/hotspot con desconexiones, cambio de fuente, baja memoria, ahorro de batería, pantalla bloqueada, reinstalación y firmas APK.

## Validación automatizada

El workflow `.github/workflows/apk.yml` incluye pruebas JVM y Node, tests de contrato multi-dispositivo, `assembleDebug` y `assembleRelease`. El estado PASS/FAIL solo puede declararse una vez verificado en GitHub Actions en el SHA final de esta rama.

Ver PR: https://github.com/musin0402/CINEMA_ZERO/pull/15
