# CINEMA ZERO 3.2.0 — Guía sin conocimientos técnicos

## Antes de empezar
Instala la APK **solo de una fuente que controles** y conecta los móviles a la misma red Wi-Fi. También sirve el punto de acceso de un móvil cuando los dispositivos pueden comunicarse entre sí. CINEMA ZERO **no transforma una TV sin Wi-Fi en una TV inalámbrica**. Android TV, Chromecast o Google Cast requieren un receptor real.

## Opción A — enseñar la pantalla del móvil
1. Abre **CINEMA ZERO** y ve a **Inicio**.
2. Toca **Compartir mi pantalla**. Si no existe sala, acepta **Crear sala y continuar**. Se prepara una pequeña fuente de demostración interna para crear la sala, pero **no necesitas seleccionar ninguna película**.
3. Acepta el cuadro oficial **Compartir pantalla** de Android. Ese permiso es obligatorio en cada sesión. La opción fácil emplea 720p y **no captura micrófono ni audio interno**; para otras calidades/opciones usa **Compartir → Elegir calidad y opciones de audio**.
4. Entra en **Salas** y pulsa **Compartir invitación**. Envía el enlace al segundo móvil conectado a la misma Wi-Fi.
5. El invitado entra con el código PIN de seis cifras que recibe en el enlace. Cuando el directo está activo, verá la pestaña **Directo**. El vídeo intenta mostrarse inicialmente sin sonido; el invitado toca **Activar sonido** si lo desea. Algunas apps y contenidos protegidos no permiten capturar imagen o audio.
6. Si no aparece imagen, toca **Reconectar**. Comprueba Wi-Fi y posibles funciones de aislamiento de clientes/AP en el router. Si persiste, el anfitrión puede detener LIVE y pedir una captura nueva.

## Opción B — ver una película juntos
1. En **Inicio** toca **Ver juntos** y elige **Vídeo del móvil**, **Enlace compatible** o **Vídeo de prueba**.
2. La sala se crea automáticamente tras preparar la fuente. Ve a **Salas** y comparte el enlace o QR.
3. El anfitrión pulsa **Abrir mando para reproducir**. Después pulsa **Reproducir** para activar la sala. Cada invitado puede necesitar tocar **Activar vídeo** una vez por las políticas de su navegador.
4. Para compartir Play/Pausa con los demás, en el mando pulsa **Permitir controles de invitados**. Ese permiso puede retirarse. Es control de la **reproducción de la sala**, no control remoto de los toques del móvil.
5. Para Android TV con receptor compatible, abre CINEMA ZERO en la TV, conéctate usando PIN y usa el mando de la TV. Chromecast necesita un receptor Cast real.

## Si algo falla
- **No sale código/QR:** activa Wi-Fi o hotspot, comprueba que la app sigue abierta con sala activa y que el móvil tiene una dirección local.
- **Los invitados no se conectan:** deben estar en la **misma red** y no puede estar activado el aislamiento de dispositivos del router. Enlaces LAN `192.168.x.x` no son enlaces de Internet público.
- **Aparece sala pero no película:** el anfitrión inicia Play desde su **mando**. El invitado toca **Activar vídeo**.
- **WebRTC conectado sin imagen:** la app espera el primer fotograma; tras un tiempo prudente reintenta una vez y ofrece guía de reconexión. Si no hay frames, probar detener y reiniciar la captura.
- **Sin sonido interno:** Android solo permite capturar audio de apps que lo autoricen; por defecto la ruta fácil es silenciosa.
- **La TV no aparece:** una TV HDMI sin Wi-Fi/Cast/Android TV requiere hardware receptor compatible. La APK por sí sola no puede añadir conexión inalámbrica a una TV clásica.
- **APK no instala encima:** una compilación Debug puede tener firma diferente; desinstalar elimina los datos locales de esa instalación. Haz copia de lo que necesites antes.

## Límites de validación
Las pruebas JVM/Node y las compilaciones Android verifican rutas y contratos, pero no sustituyen las pruebas físicas de captura, decodificación, latencia, permisos y cambio de Wi-Fi en varios móviles reales. Tampoco eliminan DRM ni convierten un enlace a una red diferente en acceso TURN real.
