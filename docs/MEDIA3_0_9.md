# CINEMA ZERO 0.9 — arquitectura y pruebas Media3

## Punto de partida
Hasta 0.8 la app anfitriona servía MP4 desde un HTTP local y el navegador invitado lo reproducía con HTMLMediaElement. El relay HLS sin DRM y el YouTube IFrame API son modos separados.

## Motor añadido
AndroidX Media3 1.11.1 (estable a noviembre de 2026):
- `media3-exoplayer`: pipeline MediaCodec, demux y reproducción local/directa.
- `media3-exoplayer-hls`: HLS VOD y live sin DRM.
- `media3-exoplayer-dash`: MPEG-DASH sin DRM.
- `media3-ui`: superficie PlayerView; controles propios superpuestos por la app.

`NativePlayerActivity` es privada (no exported). Solo acepta rutas `file://` de la app y enlaces `https://` reconocibles, sin usar YouTube como MediaItem. Inicializa ExoPlayer, desactiva repeat, presenta estado BUFFERING/READY/ENDED/ERROR, suelta player en onDestroy y pausa en onPause. El botón de repetición es explícito.

Se conserva el servidor `ShareService`/ `RoomHttpServer` existente. Media3 reproduce en **el anfitrión**; no convierte contenedores para Chrome ni envía audio al servidor. Si una sala ya está abierta, previsualizar por Media3 es independiente y no sirve como reproducción de la sesión compartida.

## Capacidades por origen
- MP4/M4V/MOV: contenedor progresivo en Media3; navegador invitado si códecs admitidos (preferentemente H.264/AAC).
- WebM: Media3; navegador HTML5 si códecs WebM admitidos. El servidor indica `Content-Type: video/webm` y mantiene solicitudes Range.
- Matroska MKV: Media3 puede abrir múltiples pistas; depende de decodificador Android (vídeo/audio). **QR no habilitado**.
- MPEG-TS (.ts/.m2ts): Media3; **QR no habilitado**.
- HLS .m3u8: Media3 vía módulo HLS; sala usa relay HLS independiente, sin DRM, con segment URLs firmadas.
- DASH .mpd: Media3 vía módulo DASH; **QR no habilitado**.
- YouTube: únicamente el reproductor oficial incrustado; requiere Internet en todos los navegadores, que puede compartirse desde el hotspot del anfitrión.

Un contenedor no asegura un códec válido. No hay software de transcodificación, FFmpeg, DRM bypass ni promesas de resolución HD artificial.

## Reglas de uso
1. En la pantalla principal elige archivo o pega enlace directo HTTPS.
2. Para verificar MKV, TS, DASH o HLS en tu realme, pulsa `Vista previa PRO · Media3`.
3. Dentro de la vista previa: Play, barra de progreso, -/+ intervalo, velocidad, calidad máxima y Encajar/Rellenar.
4. Para compartir por QR, utiliza MP4/WebM en códec reproducible por el navegador, o HLS sin DRM. Los formatos no soportados para invitado no deben iniciar la sala.
5. Para YouTube utiliza la sala oficial, nunca Media3.
6. Para probar la calidad de la fuente, compara resolución original y vídeo real; la selección de calidad solo limita pistas disponibles.

## Matriz de regresión manual
| Escenario | Resultado esperado |
| --- | --- |
| MP4 H.264/AAC local | Media3 reproduce; invitado por QR reproduce con Range |
| WebM VP8/Opus local | Media3 intenta reproducir; HTTP 200/206 devuelve video/webm; Chrome si soporta codecs |
| MKV H.264/AAC local | Media3 intenta abrir; iniciar QR queda bloqueado con mensaje |
| TS H.264/AAC local | Media3 intenta abrir; iniciar QR queda bloqueado |
| HLS VOD .m3u8 | Media3 reproduce; QR usa hls.js local sin Internet externo para invitado |
| HLS Live .m3u8 | Media3 reproduce; QR limitado por características de live/buffer |
| DASH VOD .mpd | Media3 reproduce; QR bloqueado con explicación |
| YouTube Shorts | Player oficial; sin repetir infinitamente después de terminar |
| Un vídeo de 5 segundos | Media3 queda en STATE_ENDED y exige repetir manualmente |
| Rotación horizontal/vertical | PlayerView ajusta fit, controles usables |
| Fijar/bloquear | Los botones nativos no deben obstruir la pantalla; desbloqueo accesible |
| Selección de calidad | Auto / hasta 720 / hasta 1080 solo cuando hay rendiciones alternativas |
| Wi-Fi inestable | Estado BUFFERING o error visible, sin falso mensaje de reproducción |

## Seguridad y privacidad
- No se solicita permisos de lectura de todos los archivos: se seleccionan mediante ACTION_OPEN_DOCUMENT y se copian a cache privada, límite de 1.5GB.
- URLs HTTPS se abren en Media3 en el anfitrión. Evitar incluir credenciales, tokens privados o cookies sensibles en URLs.
- Transmisión QR continúa en HTTP local con token de sala; compartir solo por Wi-Fi confiable.
- Los sistemas DRM y contenido protegido por autor no se eluden.
- APK debug desde GitHub Releases; firma de pruebas inestable, confirmar antes de instalar sobre datos existentes.

## Limitaciones conocidas / siguiente etapa
El relay DASH para invitados no existe. Para compartir MKV/TS se necesita un remux/transcode real y pruebas de rendimiento/energía (p. ej., Media3 Transformer), lo que no está incluido en 0.9. El diseño web y el motor Media3 son dos reproductores distintos. No hay pruebas instrumentadas en dispositivo físico en CI ni mediciones térmicas de varios móviles.
