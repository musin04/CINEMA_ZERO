# CINEMA ZERO 2.6 — Google Cast HLS/DASH adaptativo sin DRM

## Qué se ha implementado

- Emisión de tickets Cast owner-only también para fuentes HLS `m3u8` y MPEG-DASH `mpd`, además de MP4/WebM.
- Chromecast obtiene el manifiesto inicial por `/cast/:room?ticket=...&source=...`, sin cookie de sala.
- El servidor descarga el manifiesto de un HTTPS público validado, reutiliza el proxy existente `HlsRelay`/`DashRelay` y reescribe los segmentos firmados a rutas absolutas HTTP LAN con ticket de Cast, ID de película y firma.
- **Cada segmento y cada submanifiesto** comprueba el ticket de 256 bits, su caducidad, fuente y epoch actuales; cambiar de película o revocar Cast invalida el acceso.
- CORS y respuesta a Private Network preflight en manifest/segmentos; `Range` y `HEAD` donde los medios lo permiten. Los clientes PIN actuales conservan las rutas originales.
- Sender Android comunica a Google Default Media Receiver los tipos `application/x-mpegurl` y `application/dash+xml` para contenido adaptativo. Mando físico y control de concurrencia de 2.5.1 siguen vigentes.

## Limitaciones importantes

**No significa que cualquier plataforma privada o DRM funcione.** Se aceptan fuentes HTTPS directas accesibles por el teléfono sin tokens de origen ajenos; las playlists HLS cifradas, los MPD con DRM/protección, los manifiestos dinámicos DASH y los enlaces que necesitan cookies o cabeceras propietarias se rechazan o no son compatibles. No se extraen claves, credenciales, ni se eluden restricciones.

La autorización temporal protege el acceso a la película desde la red local, no crea una conexión a Internet para televisores antiguos ni añade tecnología Cast a una TV sin receptor. Google Default Media Receiver y los códecs del Chromecast determinan la reproducción real. No se ha probado hardware físico desde CI.

La publicación continua usando firma Debug; no se modifica TURN, Railway ni ningún servidor externo. El equipo que posea el Chromecast debe validar físicamente la carga de manifiestos, segmentos, subtítulos, reconexión, pérdida de Wi-Fi y mando antes de declararlo listo para producción.

## Validación automatizada

- `CastManifestUrlsTest`: reescritura HLS/DASH y controles de entradas.
- `CastAdaptiveHttpTest`: ticket para formatos adaptativos, preflight, revocación de rutas forjadas y firma inválida.
- Todos los tests anteriores y construcción Debug/Release Android continúan en GitHub Actions.
