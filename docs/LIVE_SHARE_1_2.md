# CINEMA ZERO 1.2 — LIVE SHARE / Diagnóstico

## Flujo de vídeo

1. El anfitrión inicia una sala normal de CINEMA ZERO y pulsa **Compartir mi pantalla · LIVE**.
2. La APK ofrece perfiles de calidad y selección opcional del micrófono. Solicita permisos de audio si se eligió micrófono, y **después** el consentimiento de MediaProjection del sistema.
3. ShareService, ya foreground con sala local, cambia el tipo del servicio a `connectedDevice|mediaProjection` antes de que ScreenCapturerAndroid use la autorización de Android.
4. LiveRtcHost captura la pantalla una sola vez; crea una pista de vídeo y opcionalmente la pista del micrófono, compartidas entre hasta cuatro conexiones RTCPeerConnection. Ajusta el bitrate máximo del RtpSender a la elección del usuario.
5. Los invitados autenticados con cookie de sala consultan `GET /api/live/TOKEN`; el botón **Ver pantalla en directo** crea oferta SDP, enviándola mediante `POST /api/live/TOKEN` con control anti-CSRF. El anfitrión produce respuesta SDP y candidatos ICE, recogidos mediante `GET ?op=poll&id=...`. El invitado envía candidatos ICE por POST.
6. Los paquetes SRTP del WebRTC se intercambian directamente entre móviles en la red local, no mediante el servidor HTTP. No configuramos STUN ni TURN ni servidores externos.
7. Al salir un invitado, el peer se cierra sin afectar a otros. La ausencia de sondeo durante 45 segundos hace caducar su peer. Al pulsar stop, apagar la sala o revocar la proyección, se liberan los peers, el capturador y las fuentes.

## Autorización y límites

- La ruta se expone solo tras autenticarse en la sala con su PIN. Cualquier persona con el código/QR puede ver el directo: comparte el QR únicamente con quien esté autorizado.
- Los invitados no pueden arrancar MediaProjection ni escoger la pantalla capturada. El permiso existe solo en Android del anfitrión y **nunca** se transmite en respuestas de estado o señalización.
- Máximo cuatro espectadores; la tasa final depende del hardware, la red y los códecs. El sistema puede mostrar negro en contenido protegido; eso no se evita.
- Audio: solo **micrófono opcional** en esta implementación. No afirmar que incluye sonido interno de todas las aplicaciones. Para Android 10+ una futura integración de AudioPlaybackCapture necesitaría respetar políticas de captura y resolver la inyección de audio en WebRTC; no se ha hecho.
- Chrome sobre una IP de hotspot puede restringir funciones o el inicio del audio. La sesión puede requerir interacción local del usuario. Si existe aislamiento de clientes entre invitados, WebRTC local puede fallar pese a funcionar el HTTP del QR.
- Todo el tráfico HTTP de control va sin TLS por LAN y es vulnerable frente a personas con acceso a una Wi-Fi hostil. Utilizar solo redes propias.

## Diagnóstico técnico

Panel plegable: resolución real si el navegador la proporciona, FPS calculados con `getVideoPlaybackQuality`, frames descartados, buffer `HTMLMediaElement.buffered`, nivel bitrate HLS, RTT de WebSocket, conexión y revisión de la fuente. `RTCPeerConnection.getStats()` informa FPS, pérdidas y jitter cuando hay vídeo entrante. La ausencia de telemetría se representa como «—».

## Checklist manual imprescindible antes de declarar compatibilidad

- Android 14/15 y 16: aceptar/cancelar MediaProjection; comprobar que nunca comienza sin aprobación y que cada nueva sesión pide consentimiento.
- Con dos móviles sobre la misma Wi-Fi/hotspot: escanear QR, introducir PIN, entrar en directo y confirmar imagen/video y (si se autoriza) micrófono.
- Probar perfiles 480p, 720p, 1080p en diferentes orientaciones y observar calidad, carga térmica, batería y pérdidas.
- Bloquear pantalla, revocar compartir desde la notificación del sistema, terminar sala, desconectar Wi-Fi y reiniciar directo: comprobar liberación de recursos.
- Comprobar que páginas/app protegidas no se saltan, no hay audio interno capturado accidentalmente, y que invitados no pueden elevar privilegios.
- Probar cuatro espectadores y un quinto: el quinto debe recibir un error controlado sin bloquear al anfitrión ni al resto.
- Medir bitrate real mediante WebRTC getStats y comprobar código de vídeo negociado. Los perfiles son límites máximos, no promesas de FPS estables.
