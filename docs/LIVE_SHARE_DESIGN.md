# LIVE SHARE — diseño futuro (NO implementado en 0.3.0)

## Objetivo
Compartir la captura de pantalla y audio de aplicaciones que lo permitan entre el anfitrión Android y los navegadores locales de la familia, sin acceso externo del invitado.

## API y permisos
- Android MediaProjectionManager.createScreenCaptureIntent(): aprobación explícita por sesión.
- Servicio en primer plano de tipo mediaProjection, permisos adecuados para Android 14+ y Android 15.
- AudioPlaybackCapture: solamente audio de aplicaciones que permitan captura; los contenidos DRM o FLAG_SECURE pueden quedar en negro o mudos.
- VideoEncoder MediaCodec H.264 (con control de bitrate adaptable); audio AAC/Opus donde esté permitido.
- Entrega a navegador: WebRTC local con establecimiento de conexión señalado por servidor HTTP de la app; TURN no es necesario dentro de una red Wi-Fi que admita tráfico entre clientes, pero hay que probar el hotspot.
- Control del anfitrión para parar captura al instante, indicador persistente y consentimiento inequívoco.
- No almacenar capturas, no acceder a pantallas de terceros, ni intentar eludir DRM.

## Pendientes para versión futura
Prueba de pantalla y audio en Android 15, capacidad WebRTC del navegador, sincronización A/V, latencia, consumo térmico, permisos/revocación, pruebas con dos dispositivos reales. **No anunciar LIVE SHARE como funcional hasta demostrarlo.**
