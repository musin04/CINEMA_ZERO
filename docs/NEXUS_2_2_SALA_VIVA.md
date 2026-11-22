# CINEMA ZERO NEXUS 2.2 — SALA VIVA

Fecha: 22/11/2026 · release `2.2.0` · Android versionCode 23

## Qué aporta realmente

La película ya no es una experiencia aislada. **Sala Viva** permite que los invitados y el anfitrión interactúen sin detener la reproducción, con un chat compartido, cinco reacciones y un área de moderación. Funciona en la **sala local LAN**, sin cuentas externas ni infraestructura remota.

- **Chat privado por sesión:** mensajes de hasta 160 caracteres Unicode, historial reciente de hasta 32 mensajes, visible en «Mi sala». Los mensajes se muestran con `textContent`; nunca se interpretan como HTML.
- **Reacciones rápidas:** ❤️ 😂 👏 😮 🔥. Se pueden enviar desde el reproductor, sin tapar el vídeo ni el iframe de YouTube, o desde el panel Sala Viva. Una señal visual junto al reproductor indica la reacción recibida.
- **Actualización real entre dispositivos:** los cambios se confirman vía `POST /api/social/{token}`, aparecen en `social` dentro del estado autenticado y activan push WebSocket al variar `socialRevision`. El sondeo HTTP existente actúa de respaldo.
- **Anfitrión:** puede pausar/reactivar mensajes y reacciones y vaciar el historial. Las herramientas no se muestran al invitado; el backend las valida con la credencial del anfitrión.
- **Android:** Inicio ofrece «Abrir Sala Viva» cuando hay sesión activa. El enlace de anfitrión lleva a la pestaña «Mi sala» mediante `#view=party`, sin afectar el PIN ni los permisos.
- **Indicación de nuevos mensajes:** el acceso «Mi sala» muestra el número de mensajes recientes mientras el usuario está viendo el reproductor.

## Seguridad y privacidad

1. El chat está protegido por el mismo token de ruta de sala y cookie privada del PIN. El servidor exige un identificador de presencia vinculado a **esa misma cookie**. No se confía en nombres/IDs autodeclarados para la atribución ni para el límite de envío.
2. Las mutaciones requieren `POST` de origen permitido y cabecera personalizada `X-Cinema-Control: 1`; el WebSocket sigue siendo **de solo lectura**.
3. Frecuencia máxima: un mensaje por 2,5 s y una reacción por 900 ms **por sesión autenticada**; respuestas 429 a spam. Longitud de chat y emojis permitidos se validan en servidor. Reacciones recientes: máximo 16; expiración aproximada 12 s.
4. El servidor mantiene chat y reacciones **solo en RAM**. No se guardan en disco, se envían a servicios externos ni se recuperan cuando se detiene/reinicia la sala. El anfitrión puede borrar los mensajes.
5. El historial de chat se distribuye a todos los invitados autenticados de la misma sala. **No es mensajería cifrada de extremo a extremo**: en una LAN HTTP, el transporte no es TLS. No transmitir datos sensibles.
6. Las reacciones/chats no se exportan al visor remoto HTTPS de Railway: el backend remoto actual está separado; issue #21.

## Arquitectura

- `core/RoomSocial.java`: estado social bounded, limpieza Unicode, serialización JSON, filtros y enfriamientos.
- `core/RoomAccess.java`: verificación de que la presencia pertenece a la cookie privada.
- `core/SharedRoom.java`: integración de la cronología social en snapshots sin modificar la revisión de reproducción.
- `core/RoomHttpServer.java`: POST de social, rechazo por no autorización, validación de tamaño y moderación.
- `core/RoomSocketBridge.java`: push inmediato cuando cambia `socialRevision`.
- `assets/watch.html`: chat, reacciones, moderación, indicador de mensajes y navegación.
- `MainActivity.java`: acceso directo desde Android a la pestaña social del anfitrión.

## Pruebas automáticas

- `RoomSocialTest`: límites, unicode/escape, rate limit, borrado y mute.
- `RoomSocialHttpTest`: cookie, PIN, presencia, suplantación, moderación y errores HTTP.
- `RoomWebSocketTest`: entrega inmediata de cambio social por WebSocket.
- `player-ui.test.cjs`: publicación de chat, render seguro, reacción junto al player, mute/unmute, clear y conexión WebSocket conservada.
- `navigation-ui.test.cjs`: controles, sistema de navegación, accesos y versión.

## Validación manual pendiente

Probar con **al menos dos móviles físicos en la misma red**: entrar con código, escribir simultáneamente, enviar reacciones repetidas, bloquear chat desde anfitrión, expulsar un invitado y confirmar que no puede seguir publicando, cerrar el navegador, reconectar, probar cámara lenta/red inestable, teclado y tamaño de texto, permisos de dispositivo y reproducción YouTube. CI verde **no certifica** por sí solo la sensación visual o de interacción en hardware real.
