# CINEMA ZERO NEXUS 1.9 — Auditoría de estructura y rediseño

## Defecto UX confirmado en 1.8

La interfaz principal de Android usaba **un único ScrollView** y añadía sucesivamente un encabezado enorme, presentación, contenido, Wi-Fi, sala/QR, LIVE Share y configuración remota. El usuario tenía que recorrer varias pantallas verticales para acceder a acciones frecuentes. La web de sala repetía ese patrón: reproductor, directo, cola, participantes, estadísticas, herramientas y notas en un único documento. La web remota exponía ocho botones de reproducción en una fila de controles prolongada.

## Arquitectura 1.9

**APK:** shell nativo con encabezado fijo y menú ⋮, contenido de una sola pestaña visible y barra inferior permanente. Cinco destinos: Inicio (estado y acciones directas), Contenido (importación o URL y herramientas secundarias desplegables), Sala (arrancar, detener y entrar como anfitrión en primer plano; QR desplegable, PIN, invitar), LIVE (captura consentida Android y acceso HTTPS con configuración desplegable) y Opciones (hotspot, receptor TV, búsqueda mDNS). Los objetos Java de todos los formularios y sus listeners se crean una vez y permanecen en memoria al cambiar de pestaña.

**Sala LAN web:** menú de cinco destinos: Reproductor, LIVE, Lista, Invitados, Opciones. Se ocultan únicamente los paneles no seleccionados con CSS, sin desmontar `<video>`, el WebSocket, los RTC peers ni los listeners. El cambio se conserva en `sessionStorage` del navegador. El acceso mediante PIN tiene mayor z-index que la navegación inferior, y el modo cine oculta la barra inferior.

**Sala HTTPS remota:** vista `video-first`; iniciar sonido, pantalla completa y salir visibles inmediatamente. Ajustes de orientación, giro, ajuste de imagen, PiP y reconexión dentro de `<details>` nativo y accesible. Sin retirar ninguno de los IDs/handlers del reproductor anterior.

## Auditoría de preservación y riesgos

| Función | Estado en el rediseño | Riesgo restante |
|---|---|---|
| Importar y compartir formatos locales/URL/YouTube | Conservado en Contenido | Códecs y DRM dependen del origen |
| Remultiplexar/transcodificar a MP4 | Conservado en herramientas desplegables | Requiere almacenamiento, CPU y códecs |
| Iniciar/detener sala y compartir QR, PIN y enlaces | Conservado en Sala | Compartir PIN equivale a permitir acceso |
| Captura de pantalla Android y audio | Conservado en LIVE | MediaProjection requiere consentimiento y bloquea contenidos protegidos |
| LIVE remoto con PIN y STUN | Conservado en LIVE/servidor HTTPS | TURN no se ha habilitado ni probado en producción |
| Sala LAN: reproducción, cola, permisos y expulsión | Controles bajo sus pestañas | Pruebas WebRTC físicas pendientes |
| WebSocket y sincronización de película | No se reinician al cambiar de vista | Probar transición entre pestañas bajo carga real |
| Pantalla completa, orientación, PiP | Conservados en LIVE y web remota | Algunas APIs de navegador no están soportadas |
| Android TV y hotspot | Conservados en Opciones y menú ⋮ | Probar con mando y Android TV físico |

## Pruebas de aceptación

- El shell Android tiene exactamente cinco destinos; solo uno se muestra y los formularios no se reinstancian al cambiar de sección.
- El primer acceso muestra Inicio con el estado real, y las acciones rápidas llevan al lugar correspondiente.
- La sala LAN tiene cinco pestañas con ARIA, y su test emula el paso por Lista, Invitados, Opciones, LIVE y Reproductor sin duplicar WebSockets.
- El acceso PIN nunca queda cubierto por la barra inferior; incluso en móvil permanece encima de ella.
- El visor remoto conserva todos los controles esenciales y secundarios dentro de un menú desplegable.
- Android Debug y Release se compilan, y se conserva el workflow de publicación solo con CI verde.
- La navegación de dispositivos físicos, distribución visual, voz, Android TV real y reproducción de vídeo necesitan pruebas manuales adicionales.

**Nota de alcance:** esto es una refactorización visual y de navegación, no una solución para DRM, TURN sin infraestructura ni compatibilidad física universal. Los enlaces y claves de anfitrión nunca deben publicarse en el repositorio.
