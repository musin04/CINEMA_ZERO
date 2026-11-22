# CINEMA ZERO 2.3.0 — LUMEN Visual Architecture

22 de noviembre de 2026 · versionCode 24

## Qué cambia

LUMEN es una reestructuración visual integral. Sustituye el grafito monocolor de NEXUS 2.2 por **azul noche con focos luminosos**, reflejos controlados y acentos con significado: azul para reproducir/conectar, dorado para contenido y diagnóstico, coral para emisión, menta para dispositivos/seguridad y lavanda para conversación o conexión remota. No son colores aleatorios.

### Android: Inicio

1. Primero aparece el estado operativo y el botón principal de sesión, que cambia cuando la sala está activa.
2. Un hero compacto recuerda en dos líneas la misión del producto.
3. Cuatro tarjetas ilustradas con SVG nativos (`VectorDrawable`): Ver juntos, Sala Viva, LIVE Share y Dispositivos. Cada una describe exactamente qué permite hacer y es un botón real.
4. La ayuda queda plegada: no hay manual permanente ocupando la pantalla.
5. Barra inferior con pictogramas vectoriales que responden a los cambios de pestaña; conserva los cuatro destinos existentes.

### Android: Más

La galería sustituye el muro de controles por cuatro accesos: **Wi-Fi y red**, **Android TV**, **Diagnóstico** y **Privacidad**. Al abrir uno, la galería desaparece y se muestran únicamente los controles relevantes con un botón para volver. Los objetos de interfaz anteriores no se duplican: TV discovery y apertura del receptor mantienen sus listeners originales mediante `moveControl`.

LIVE Share mantiene la captura principal visible; la configuración avanzada de conexión entre redes aparece solo al pulsar la tarjeta ilustrada «Conectar otra red». No se cambian las claves, los permisos de MediaProjection ni los requisitos HTTPS/TURN.

### Sala web LAN

- Navegación con cuatro ilustraciones SVG monocromas; la selección tiene una iluminación azul discreta.
- Reproductor más contrastado, superficies azul noche y estado operacional visible.
- La pestaña **Más** abre una galería de opciones ilustradas: calidad real, diagnóstico, ayuda y Vista TV.
- Las tarjetas activan los controles existentes; solo aparece la subsección solicitada, con un botón para volver.
- SALA VIVA mantiene su chat, historial limitado, moderación y reacciones. La nueva apariencia no cambia la API de social ni los WebSocket.

### Visor remoto HTTPS

El acceso por PIN y sus controles son los mismos, pero el área de herramientas avanzadas contiene ahora cinco ilustraciones vectoriales explicativas: Horizontal, Girar, Ajustar, Ventana flotante y Reconectar. La funcionalidad del vídeo WebRTC no se modifica.

### Marca y diseño

Se actualizan el icono de Android, banner Android TV, colores de Media3, el tema nativo de diálogos y barra de estado, la sala web y el cliente remoto. El sistema usa **10 recursos XML vectoriales**, incluidos art/movie, room, live, chat, wifi, tv, diagnostics, privacy, queue e invite, sin descarga de imágenes externas.

Tokens principales: fondo `#0B1220`, tarjeta `#162235`, tarjeta elevada `#203047`, texto `#F5F8FF`, subtítulo `#B1C3D6`, acción `#83CAFF`. Las parejas principales de texto/fondo cumplen WCAG AA 4.5:1 según la prueba estructural.

## Regresión y limitaciones honestas

- Conserva control de anfitrión, PIN, enlace de invitación, QR, cola, WebRTC, audio, fuente local/web y compatibilidad offline de LAN.
- Verificaciones automáticas: 10 vectores, selección real de categorías Android, navegación atrás, etiquetas, botones conservados, contraste, modo TV, diagnóstico de web, pruebas de servidor y compilación Android Debug/Release.
- **Sin pruebas visuales físicas** en dispositivos de 320/360/412/600 dp, TV ni TalkBack. La ejecución de CI no prueba el aspecto real de fuentes, orientación o teclado.
- **El frontend Railway en producción sigue independiente:** editar `remote/watch/index.html` en GitHub no despliega automáticamente el servicio Railway; issue #21.
- APK publicada por CI es Debug. Si las firmas anteriores difieren, Android puede no permitir instalarla como actualización; evitar desinstalar sin respaldar datos.
