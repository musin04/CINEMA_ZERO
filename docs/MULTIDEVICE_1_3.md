# CINEMA ZERO 1.3 — Bloque 10 · Experiencia multidispositivo

## Soporte por plataforma

| Plataforma | Entrada | Reproducción | Controles |
| --- | --- | --- | --- |
| Móvil Android | App anfitriona + QR invitado | MP4, WebM, HLS, YouTube oficial, Live Share | Táctil y botones grandes |
| Tablet Android | App anfitriona + modo receptor Media3 | MP4, WebM, HLS nativos; navegador invitado conserva YouTube/WebRTC | Disposición centrada, controles táctiles y teclado |
| Android TV / Google TV | Acceso CINEMA ZERO TV desde el lanzador | Receptor nativo Media3 para MP4, WebM y HLS | Mando D-pad, OK, Atrás, Play/Pause cuando está autorizado |
| Navegador de salón | URL privada de la sala, navegador actualizado | Como navegador normal si el dispositivo soporta códecs/YouTube/WebRTC | Botón Vista TV, indicador de foco y flechas direccionales |

**Límites:** esta iteración no integra el reproductor oficial YouTube ni un receptor WebRTC Live Share en el reproductor **nativo** de Android TV. Esos contenidos siguen disponibles en la sala web de navegadores compatibles, pero no se promete que un TV disponga de navegador. La APK conserva intactas las funciones del anfitrión.

## Android TV: instrucciones de uso

1. Instala CINEMA ZERO APK 1.3 en el televisor o caja Android TV (API 26 o superior). Aparece una entrada del lanzador **CINEMA ZERO TV** a través de `LEANBACK_LAUNCHER` y un banner 320×180.
2. En otro móvil Android, crea la sala CINEMA ZERO como siempre. Mantén los dos dispositivos en la misma Wi-Fi u hotspot, sin aislamiento de clientes. **Pulsa «Hacer visible esta sala para Android TV (5 min)»** en el anfitrión para activar el descubrimiento; se apaga automáticamente. Puedes desactivarlo antes.
3. En el televisor, pulsa **Buscar salas**. La aplicación intenta resolver mDNS `_cinemazero._tcp.`. Selecciona la sala y escribe los **seis dígitos del PIN** que aparecen en el anfitrión.
4. Si la red bloquea mDNS, usa el campo de **enlace privado** para introducir el URL completo del QR desde el mando o desde un teclado conectado; introduce también el PIN.
5. Al conectar, se crea una sesión HTTP con cookie temporal. El televisor solicita el estado cada ~1 segundo y abre automáticamente MP4/WebM/HLS con Media3, sin navegador y sin servidores externos.
6. Flechas del mando: cambiar foco; OK: activar; Atrás: salir del modo cine; PLAY/PAUSE del mando: controlar la sala **solo si el anfitrión lo autoriza**. Los invitados no pueden cambiar permisos ni gestionar cola.
7. Pulsa **Pantalla cine** para ver el vídeo sin el panel lateral; **Sincronizar** para recuperar desfase; vuelve con Atrás. El panel muestra resolución de pista, FPS declarados y búfer; nunca muestra valores inventados.

**Privacidad de mDNS:** desactivado por defecto; solo se anuncia si el anfitrión lo permite explícitamente durante un máximo de cinco minutos. El anuncio en la red local transmite el nombre de servicio y el **identificador aleatorio de ruta de la sala** para facilitar el emparejamiento. No transmite el PIN ni el secreto del anfitrión. Esto hace que el identificador de la sala sea visible para quienes tengan acceso a la misma LAN durante el anuncio. El PIN, las sesiones temporales y el bloqueo de intentos siguen siendo obligatorios. Por ello debe utilizarse únicamente en redes de confianza. En redes inseguras se recomienda no iniciar la sala; el HTTP LAN no está cifrado.

## Adaptación web

- Entre ~731 y 1180 px: controles en cuadrícula con seis columnas, progresos y tarjetas legibles sin desbordamiento.
- Botón **Vista TV** activa la interfaz de sofá, botones de 60 px y anillos de foco grandes.
- Flechas: navegación al elemento vecino visible; teclas F (cine) y T (vista TV); los campos de texto y búsqueda no quedan capturados por los atajos.
- El PIN y el modo cine, la cola, la sincronización, HLS, YouTube y WebRTC originales se conservan en la interfaz web; D-pad en iframes de terceros depende del proveedor y navegador.

## Comprobaciones de aceptación en dispositivos reales

1. Móvil 360–430 dp: acceso con QR/PIN; ninguna pulsación perdida; autoavance; vídeo vertical y horizontal.
2. Tablet 800–1200 px: sin recortes; rotación; botones y tarjeta de diagnóstico; reanudación de app.
3. Android TV físico: aparición del banner y lanzador, navegación integral con D-pad y teclado del sistema, Wi-Fi mDNS y enlace manual; no requerir pantalla táctil.
4. TV receptor MP4 1080p y HLS adaptable: autenticar, verificar cookie en segmentos, pausar anfitrión, cambiar cola, buscar sincronía, desconectar y reconectar.
5. Denegar PIN, probar dirección pública y URL desconocida: no deben conectar; invitados sin control autorizado deben ver botones deshabilitados.
6. Live Share y YouTube en navegador de TV, únicamente si la app de navegador los soporta; no atribuir compatibilidad universal.
7. Verificar Android 14/15 y 16, dispositivos con codecs limitados, cambios de red y ahorro de energía.
8. Validar las pruebas Play Store de TV (banner, accesibilidad, calidad de interfaz) antes de distribución comercial: una compilación verde no certifica Google Play.

## Referencias Android oficiales

- <https://developer.android.com/training/tv/get-started/create>
- <https://developer.android.com/training/tv/get-started/navigation>
- <https://developer.android.com/reference/android/net/nsd/NsdManager>
- <https://developer.android.com/media/media3/exoplayer/network-stacks>
