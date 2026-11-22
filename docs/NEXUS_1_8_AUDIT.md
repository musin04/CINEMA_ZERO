# CINEMA ZERO 1.8.0 — Auditoría forense de la web y LIVE SHARE

**Fecha:** 22 de noviembre de 2026. **Alcance:** fuente Android MediaProjection/WebRTC, sala local `app/src/main/assets/watch.html`, receptor remoto `remote/watch/index.html` + `viewer.js`, pruebas y accesibilidad.

## Hallazgos comprobados y correcciones

| Severidad | Hallazgo en 1.7.0 | Cambio 1.8.0 | Evidencia |
| --- | --- | --- | --- |
| Alta | Resolución capturada calculada una sola vez al iniciar; girar el anfitrión podía mantener orientación antigua | `LiveRtcHost` escucha cambios de pantalla y, en Android 14+, `MediaProjection.Callback.onCapturedContentResize`. Llama `ScreenCapturerAndroid.changeCaptureFormat` sin volver a pedir captura | Revisión del código; compilación Android y prueba contractual |
| Alta | Visor LIVE local diferente del modo cine: vídeo con máximo 65vh y sin controles fullscreen/horizontal | Vista adaptable, pantalla completa con fallback CSS para orígenes LAN no seguros, botón Horizontal, giro local de 90° en pasos de 90°, ajuste `contain/cover` y botón de reconexión | `tests/player-ui.test.cjs` |
| Alta | Receptor HTTPS remoto sin controles de orientación, solo vídeo y reconexión | Igualación del visor remoto: fullscreen, pantalla horizontal, giro manual 0/90/180/270, ajuste a pantalla y PiP donde esté disponible | `remote/test/viewer.test.mjs` |
| Media | Cambios de aspecto durante LIVE no actualizaban las medidas de contenedor | Escucha `video.resize` y `window.resize`, calcula relación de aspecto y muestra resolución real y vertical/horizontal | Pruebas del visor + fuente |
| Media | Navegadores podían negar orientación forzada | `screen.orientation.lock('landscape')` solo tras solicitar fullscreen; si no se admite, aviso y alternativa visual sin prometer rotación del sistema | Test de entorno compatible y no compatible |
| Media | Usuarios no podían minimizar el directo a ventana flotante desde controles de la sala | Botón Picture-in-Picture solo con API soportada, con aviso cuando no se permite | Pruebas y contrato web |
| Media | `object-fit: contain` único en LIVE: barras que no se podían gestionar | Alternar Encajar/Rellenar; `cover` puede recortar contenido y se deja como elección explícita | Test de clase CSS |
| Media | Algunas vistas de pantalla completa en HTTP local carecen de permiso Fullscreen API | Modo inmersivo CSS con `100dvh`, gestión de barras de seguridad y botón para salir | Test de fallback |

## Comportamiento esperado

1. **Emisor:** inicia LIVE SHARE concediendo permiso Android una sola vez; al girar el móvil entre vertical y horizontal, el tamaño del capturador se actualiza sin cortar las conexiones WebRTC establecidas. En Android 14+ se respeta el tamaño de una ventana parcial compartida.
2. **Receptor móvil:** gira físicamente el móvil con giro automático habilitado, o pulsa **Horizontal**, que intenta fullscreen + bloqueo de orientación si el navegador permite ambas APIs. Si no funciona, **Girar 90°** rota únicamente el vídeo recibido, nunca controla físicamente la pantalla del emisor.
3. **Receptor TV/PC:** usa pantalla completa y Encajar/Rellenar; el contenido adapta su relación de aspecto. **Ventana flotante** requiere API PiP. 
4. **Sin duplicar señales:** estos controles son locales al receptor, no modifican la cola de reproducción ni los permisos del anfitrión.

## Qué NO puede garantizarse únicamente con CI

- La grabación/visualización de aplicaciones protegidas por DRM o `FLAG_SECURE` está restringida por Android.
- Algunos iPhone y navegadores no admiten `screen.orientation.lock()`. El giro manual sí es funcional al nivel CSS y está disponible como alternativa.
- Los fotogramas pueden variar al rotar; los decodificadores y dispositivos deben soportar cambios dinámicos de resolución.
- Se necesita una sesión real Android+Android/iOS/TV para validar giro, sonido, fps, autonomía, cortes Wi-Fi, WebRTC ICE y cambio de NAT. **Las pruebas automatizadas no prueban un relay TURN en producción.**
- Railway aloja señalización HTTPS; en el estado actual la cuenta TURN gestionada no está configurada, por lo que redes restrictivas pueden seguir sin conectar. No se ha autorizado gasto en un proveedor TURN.

## Próximos trabajos recomendados, por prioridad

**P0:** probar giro varias veces durante 10 minutos en dos dispositivos reales, confirmar que el flujo sigue con audio y detectar pantalla negra o letterboxing. Habilitar TURN con consentimiento de facturación cuando sea necesario.  
**P1:** medir jitter, fotogramas perdidos y latencia durante la rotación; ajustar bitrate automáticamente según pérdida y conexión elegida.  
**P2:** controles de audio remoto consistentes entre micrófono y PCM interno, idioma/leyendas, indicador de consumo móvil, optimización de batería y restablecimiento de sesión tras reinicio de servicio.  
**P3:** pruebas visuales automatizadas de Chrome Android, Safari iOS, escritorio y WebView de Android TV, incluyendo teclado/mandos y accesibilidad.

**Veredicto:** cambios sobre funciones concretas y comprobables; no existe una “compatibilidad universal” que pueda imponerse a navegadores, DRM o firewalls. El estado de CI y la prueba física se deben informar por separado.
