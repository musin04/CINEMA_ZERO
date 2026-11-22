# CINEMA ZERO 2.4.0 — Ecosistema multidispositivo

## Resultado

Una sola sala en la misma Wi-Fi con **roles y continuidad real**:

- **Android anfitrión = mando:** nueva `RemoteControlActivity` nativa con reproducción, pausa, saltos de ±15 segundos, repetir vídeo, avance de cola, televisores conectados, activación opcional de descubrimiento TV e invitación para tablet. Se abre desde la tarjeta **Ecosistema** de Inicio o desde Más → Android TV. No necesita cargar un vídeo en el móvil.
- **Android TV / Google TV = pantalla principal:** la aplicación receptora preexistente `TvRoomActivity` se anuncia con `device=tv` y utiliza Media3. El anfitrión puede seleccionarla desde el mando. Al continuar, recibe la fuente y la posición del reloj de sala, compensando desfases, sin volver a empezar el vídeo.
- **Tablet = segunda pantalla:** el mismo APK 2.4 incluye `TabletCompanionActivity`, un modo instalado con WebView encerrado en la LAN: pega el enlace privado `/room/TOKEN#pin=...&view=companion`, entra con PIN y consulta título, posición, TV elegida, usuarios, cola, chat y reacciones. También funciona abriendo ese enlace en el navegador. Companion no inicializa el reproductor ni descarga el vídeo; ver vídeo allí requiere una pulsación explícita.
- **Continuidad:** la selección de pantalla (`/api/display/TOKEN`) conserva `position`, `revision`, `sourceEpoch` y `queueIndex`; la reproducción y el envío de medios siguen alojados en el Android anfitrión. Cambiar de TV no guarda una copia del archivo ni crea un segundo servidor.

## Instrucciones reales

1. Instala CINEMA ZERO 2.4.0 en Android anfitrión y Android TV / Google TV. Los tres dispositivos deben estar en la misma Wi-Fi o punto de acceso.
2. En el móvil anfitrión selecciona un vídeo y crea una sala privada.
3. Abre **Ecosistema → Mando de cine**, pulsa **Hacer visible la sala para TV (5 min)** si necesitas descubrirla, y en la TV abre CINEMA ZERO → busca sala o introduce el enlace → escribe PIN.
4. Cuando en el mando aparezca la TV, pulsa **Continuar en TV**. Si estaba en pausa, empieza a reproducir a partir del mismo tiempo; si estaba reproduciendo, no se reinicia.
5. Desde el mando toca **Compartir enlace para tablet**. En la tablet Android con CINEMA ZERO instalado, abre Inicio → Ecosistema → **Unirme como segunda pantalla** y pega el enlace privado (o ábrelo directamente en el navegador). No reproduce audio duplicado.
6. Puedes pausar, saltar, reanudar o avanzar la cola desde el móvil; las otras pantallas siguen el estado central.

## Integración y seguridad

- La identidad de TV se publica solamente mediante el campo `caps=device=tv` del heartbeat autenticado con sesión PIN. No se confía en nombres de dispositivo para distinguir TV.
- `/api/display/TOKEN` requiere **cookie privada de PIN + `X-Cinema-Owner` válida + `X-Cinema-Control: 1`** y rechaza origen cruzado. Los permisos de reproducción para invitados no incluyen seleccionar una pantalla.
- El servidor comprueba que la TV asignada esté conectada y que su identidad coincida. No se puede seleccionar una tablet, un navegador normal, el mando ni un dispositivo desconectado.
- La elección cambia `deviceRevision`, no la revisión de vídeo, y se publica inmediatamente por WebSocket. Si la TV sale o es expulsada, desaparece como pantalla principal.
- El secreto del anfitrión se utiliza solo en el mando nativo y nunca se incluye en los enlaces de segunda pantalla ni en el JSON público a invitados autenticados.
- La retransmisión LAN y el acceso por PIN conservan sus límites de seguridad: HTTP local sin cifrado; solo Wi-Fi de confianza.

## Limitaciones

- **No es Google Cast ni Miracast.** La televisión necesita Android TV/Google TV con el receptor CINEMA ZERO instalado (o acceso al visor web LAN compatible).
- **No es migración de archivos ni un reproductor de vídeo en la tablet.** El Android anfitrión permanece encendido y sigue alojando la sala; la continuidad no funciona después de detener la sala o en otra Wi-Fi.
- La selección TV se puede mostrar antes de que el decodificador termine de cargar: la reproducción real depende del códec, la red y los permisos del dispositivo.
- No hay tests físicos aquí de Bluetooth, mandos físicos, modelos Samsung/LG que no tengan Android TV, ni sincronización audiovisual milisegundo a milisegundo.
- Conexión remota entre redes distintas continúa necesitando la infraestructura HTTPS y TURN ya prevista; este sistema es **LAN local**.
- La APK de distribución automática es Debug firmada; puede requerir desinstalación si existe una versión con otra firma. Respaldar datos antes.

## Seguridad del Companion instalado

La tablet solo acepta rutas de sala HTTP con IPv4 privada y puerto 8765 validadas por `TvRoomLink`. Reconstruye el enlace eliminando cualquier parámetro `owner`, conserva únicamente el PIN de invitado y `view=companion`, y bloquea navegaciones de primer nivel fuera de su propia sala. WebView deshabilita acceso a archivos y contenido local, rechaza permisos de cámara/micrófono y exige gesto para reproducción multimedia. No requiere hosting público ni una segunda base de datos.
