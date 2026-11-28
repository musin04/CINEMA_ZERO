# CINEMA PRO 3.2.12 — Imperial (candidato de madurez, versionCode 46)

Android anfitrión, sala privada LAN, reproductor web sincronizado, Android TV, Cast compatible y LIVE Share. Esta rama contiene el rediseño Imperial y las correcciones de estabilidad y rendimiento. No se considera una publicación final hasta validar los dispositivos físicos y la firma.

**Instalación de prueba:** [Codemagic](https://codemagic.io/apps) → CINEMA_ZERO → `feat/cinema-pro-ecosystem-20261128` → CINEMA PRO - Android ARM64. Descarga la APK y consulta BUILD-INFO.txt y SHA256SUMS.txt. No desinstales una versión previa por un conflicto de firma sin respaldar datos.

**Ecosistema Cinema Pro (candidata):** Cinema Moments comparte instantes, Cinema Compass explica el estado local y recupera la sincronización de forma limitada, y la invitación Companion conecta una segunda pantalla sin duplicar la reproducción. [Arquitectura y límites](docs/CINEMA_ECOSYSTEM.md).

[Guía de aceptación y publicación](docs/PRODUCTION_READINESS.md) · [Código en revisión](https://github.com/musin04/CINEMA_ZERO/pull/50)

---

# CINEMA ZERO 3.1.1 — REPARACIÓN DE REPRODUCCIÓN

**Corrección del botón «▶ Reproducir» desactivado.** Android TV ahora permite activar el vídeo local cuando la sala ya está reproduciendo y explica cómo obtener permiso cuando está pausada. Los invitados web ven instrucciones en vez de un botón gris. Desde **Salas → Abrir mando para reproducir**, el anfitrión puede iniciar la película y permitir/restringir controles de invitados con confirmación. Conserva por defecto las restricciones de acceso, PIN, LIVE Share, Cast y todo el diseño AURA 3.1.

[Detalles y pruebas de permisos](docs/PLAYBACK_CONTROLS_3_1_1.md) · [APK más reciente](https://github.com/musin04/CINEMA_ZERO/releases)

---

# CINEMA ZERO 3.1.0 — AURA Premium

**Nuevo diseño violeta y negro aprobado**: portada de cine original offline, cabecera «CINEMA ZERO», botón «Ver juntos», tarjetas directas **Vídeo local / Enlace / Demostración**, navegación inferior **Inicio / Salas / Actividad / Perfil**, invitación con QR real y PIN privado, selector de TV/Cast y vista de autorreparación. El reproductor Media3 y las vistas Android TV/web comparten la paleta. Conserva todas las funciones y flujos ONE TAP 3.0.

**Versión Android:** `3.1.0` / `versionCode 31` · [Documentación y límites](docs/AURA_PREMIUM_3_1.md) · [Últimas APK](https://github.com/musin04/CINEMA_ZERO/releases).

Los instaladores automáticos de GitHub son APK Debug de prueba. Una Release de producción requiere firma estable y pruebas físicas de Cast, Android TV y distintas pantallas.

---

# CINEMA ZERO 3.0.0 — ONE TAP

**Ver juntos con un toque:** botón principal para importar un vídeo, pegar un enlace compatible o usar la demostración; crea la sala en cuanto el contenido queda preparado. Comprueba la conexión local y explica los pasos necesarios sin bloquear el acceso a las opciones avanzadas. Las pantallas compatibles se descubren mediante el SDK Google Cast y presencia de receptores Android TV autenticados; no se muestra una TV como preparada sin su confirmación. El mando recupera conexiones LAN con reintentos limitados y se adapta a una nueva IP privada solo para la misma sala. El QR se genera fuera del hilo de interfaz.

**Se mantienen** Cast HLS/DASH compatible sin DRM, WebRTC LIVE Share, PIN, cola, chat, tablet Companion, Android TV y la distribución de APKs ligeras ARM64/ARM32. La conexión remota TURN sigue requiriendo una infraestructura real; no se eluden los permisos Android ni las restricciones de reproducción.

Versión Android `3.0.0` · versionCode `30`. [Detalles técnicos y límites de ONE TAP](docs/ONE_TAP_3_0.md).

---

# CINEMA ZERO 2.6.1 — APK OPTIMIZADA

**Tres instaladores sin eliminar funcionalidades:** ARM64 ligera, ARM32 ligera y universal para máxima compatibilidad. La CI verifica las firmas, versión, bibliotecas nativas y tamaño real; el compilado Release también tiene R8 y reducción de recursos. Mantiene WebRTC, Cast, HLS/DASH, Android TV, Tablet Companion, PIN, chat, cola y LIVE Share.

**Descarga:** [última versión](https://github.com/musin04/CINEMA_ZERO/releases) · [Guía técnica y límites de la optimización](docs/APK_SIZE_2_6_1.md). La APK automatizada sigue siendo de pruebas (Debug); el Release optimizado requiere firma legítima del propietario.

---

# CINEMA ZERO 2.5.0 — CAST + CONTINUIDAD SEGURA

**Google Cast real** desde el mando Android: receptor detectado con SDK oficial, carga MP4/WebM en Chromecast compatible desde el servidor local, controles de reproducción y posición, y enlaces temporales de 256 bits (4 h) para que la TV lea el vídeo sin recibir PIN o credenciales del anfitrión. La sesión LAN sigue siendo privada y el enlace temporal se revoca al terminar.

**Android TV**: selección de pantalla principal solo si el decodificador indica READY o PLAYING; el mando informa «confirmado» únicamente cuando la TV reporta PLAYING. **Tablet Companion, cola, chat, LIVE Share y PIN** se preservan.

**Cómo probar:** crea una sala MP4/H.264/AAC, abre **Inicio → Ecosistema → Mando**, pulsa el nuevo icono Google Cast, elige tu Chromecast y comprueba la reproducción. El móvil y el receptor deben compartir Wi-Fi y poder comunicarse entre sí. Un televisor sin Cast necesita un receptor compatible; esta función no añade hardware inalámbrico.

Versión Android `2.5.0` · versionCode `26`. [Arquitectura, seguridad y matriz de pruebas](docs/NEXUS_2_5_CAST.md).

**Límites:** no se garantizan DRM/YouTube, todos los códecs, salida Cast desde HLS/DASH privado, ni sincronización bidireccional inmediata desde el mando físico del Chromecast. Compilación CI ≠ prueba física. La APK publicada automáticamente es Debug; la firma permanente exige clave del propietario. El servidor Railway actual sigue pendiente de alineación (#21).

---

# CINEMA ZERO 2.4.0 — ECOSISTEMA MULTIDISPOSITIVO

**Móvil como mando · Android TV como pantalla principal · tablet como segunda pantalla · continuidad sin perder la posición.** Nueva pantalla Android de control de sala con botones de reproducción, pausa, ±15 segundos, avance de cola y selección segura de TV. La segunda pantalla muestra chat, reacciones, cola y dispositivos sin descargar ni reproducir otro vídeo.

**Cómo empezar:** inicia una sala con el Android anfitrión, abre **Inicio → Ecosistema**, activa si quieres descubrimiento Android TV, une el receptor con el PIN y toca **Continuar en TV**. Comparte después el enlace **Tablet Companion** desde el mismo mando. Todo funciona en la misma red local, sin hosting adicional.

Versión Android `2.4.0` · versionCode `25`. [Guía técnica, pruebas, seguridad y límites](docs/NEXUS_2_4_ECOSISTEMA_MULTIDISPOSITIVO.md).

**Importante:** la TV debe tener Android TV/Google TV y un receptor compatible; no equivale a Cast universal. El Android anfitrión debe mantener la sala activa. El APK automático es Debug, por lo que una firma distinta puede impedir actualizar una instalación previa sin desinstalar.

---

# CINEMA ZERO NEXUS 2.3.0 — LUMEN

**Rediseño visual completo y funcional de Inicio, Más, sala web LAN y visor remoto.** La identidad LUMEN reemplaza el aspecto gris apagado por azul noche, contraste alto, iluminación contenida y acentos semánticos. Las funciones disponen de **10 ilustraciones vectoriales propias** y descripciones comprensibles: Ver juntos, Sala Viva, LIVE Share, dispositivos, Wi-Fi, TV, diagnóstico, privacidad, cola e invitaciones.

**Menos desplazamiento y menos ruido:** Inicio ofrece cuatro tarjetas interactivas; Más presenta cuatro categorías visuales, cada una abre exclusivamente sus controles reales; las opciones remotas se despliegan solo cuando se solicitan. La sala web tiene galería de herramientas con modo diagnóstico, calidad y TV. No se alteran WebRTC, PIN, cola, chat ni sincronización.

Versión Android `2.3.0`, código `24`. [Ver diseño, pruebas y limitaciones](docs/NEXUS_2_3_LUMEN_VISUAL_ARCHITECTURE.md).

**Importante:** la APK CI es Debug y el visor remoto alojado en Railway no se actualiza automáticamente al modificar GitHub. Todavía hace falta validación visual en dispositivos físicos.

---

# CINEMA ZERO NEXUS 2.2.0 — SALA VIVA

**Nueva funcionalidad social real para las salas LAN.** La sala incorpora chat de grupo privado, reacciones ❤️ 😂 👏 😮 🔥 durante la película, avisos de nuevos mensajes y moderación para el anfitrión. Los eventos viajan por el WebSocket local autenticado y se respaldan por HTTP, sin usar cuentas, bases de datos o servidores de pago. Los invitados solo participan después del PIN; cada sesión está limitada contra spam. El anfitrión dispone de un acceso directo en Android.

**Límites:** solo salas LAN (no el servidor remoto de Railway), historial temporal en memoria, sin cifrado extremo a extremo, validación física pendiente. La firma Debug puede impedir actualizar sobre instalaciones firmadas de otro modo.

[Especificaciones, seguridad y pruebas de Sala Viva 2.2](docs/NEXUS_2_2_SALA_VIVA.md).

---

# CINEMA ZERO NEXUS 2.1.0 — EXPERIENCIA REDISEÑADA

**Versión Android 2.1.0 (versionCode 22).** No es otro retoque de colores. El flujo se ha reestructurado en **Inicio / Mi sesión / Directo / Más**, con una única sesión guiada **Elegir → Crear → Invitar** y un selector exclusivo **Archivo / Enlace**. La sala web reúne lista e invitados en «Mi sala» y ofrece accesos directos desde el reproductor; el visor remoto solicita el PIN antes de mostrar el vídeo. Los controles anteriores se conservan, sin cambiar WebRTC, sincronización, PIN ni formatos.

[Diseño y pruebas de la experiencia 2.1](docs/NEXUS_2_1_TASK_FIRST_UX.md). El backend Railway actualmente no se actualiza automáticamente con el código del repositorio (issue #21).

---

# CINEMA ZERO NEXUS 2.0.0 — STUDIO · DISEÑO GRAFITO

**Versión 2.0.0 (versionCode 21).** Rediseño integral del aspecto visual: una paleta grafito y gris azulado, superficies limpias, tipografía y espaciados consistentes, botones jerarquizados, feedback táctil y menos distracciones. Inicio prioriza el estado real y las acciones principales; la navegación inferior de cinco pantallas, los controles y los formularios se preservan. Se actualizan también la sala LAN web, el visor HTTPS versionado, Media3, Android TV, el icono y el banner. Las pruebas automatizadas validan contratos de navegación y contraste de texto.

**No se cambia:** sincronización, permisos, PIN, MediaProjection/WebRTC, capacidades de códecs ni configuración TURN. La versión del visor remoto en el repositorio no se publica automáticamente en el servidor Railway activo, cuya fuente todavía está desacoplada del repositorio (véase issue #21). La validación visual en dispositivos físicos sigue siendo necesaria.

[Documento del sistema visual 2.0](docs/NEXUS_2_0_VISUAL_SYSTEM.md) · [Seguimiento del servidor Railway](https://github.com/musin04/CINEMA_ZERO/issues/21).

---

# CINEMA ZERO NEXUS 1.9.0 — STUDIO · NAVEGACIÓN REDISEÑADA

**Versión 1.9.0 (versionCode 19).** Rediseño de la experiencia: la APK ya no muestra todas las funciones en un mismo desplazamiento. Presenta cinco pantallas (Inicio, Contenido, Sala, LIVE y Opciones), barra inferior fija, menú desplegable y herramientas avanzadas ocultables. La web LAN usa pestañas Reproductor, LIVE, Lista, Invitados y Opciones, con la sesión WebRTC y los controles montados durante los cambios de vista. El visor HTTPS prioriza el vídeo con configuración plegable. Se preservan las funciones existentes.

**Herencia 1.8:** La captura Android cambia de tamaño con la rotación de pantalla y con los cambios de ventana capturada en Android 14+. No solicita una segunda autorización MediaProjection. El visor web local y el remoto incorporan pantalla completa, intento de bloqueo horizontal, giro visual manual de 90°/180°/270°, ajuste Encajar/Rellenar, modo Picture-in-Picture cuando el navegador lo permita, estado de orientación/resolución y reconexión.

**Importante:** bloquear la orientación de un dispositivo ajeno no siempre es posible por políticas del navegador; se ofrece alternativa de rotación manual. La señalización HTTPS remota permanece en Railway. TURN externo sigue sin activarse y el paso por redes muy restrictivas necesita proveedor de relay. No se ha demostrado reproducción entre dispositivos físicos ni captura de contenido protegido.

[Auditoría estructural 1.9](docs/NEXUS_1_9_DESIGN_AUDIT.md) · [Auditoría técnica 1.8](docs/NEXUS_1_8_AUDIT.md).

---

# CINEMA ZERO NEXUS 1.7.0 — LIVE SHARE REMOTO ROBUSTO

**VersionCode 17.** Corregido el bloqueo de candidatos ICE en lotes de más de 32, reintentos de ICE en el visor, detección del tipo de ruta (directa/relay) y servicio de credenciales temporales Cloudflare TURN opcional en backend. Tests contractuales, simulación de cliente web y pruebas de integración. La APK no puede romper el cifrado de contenidos DRM ni evitar todos los firewalls y restricciones del proveedor.

**Servidor HTTPS realmente desplegado:** https://cinema-zero-https-production.up.railway.app/health. Esta señalización remota usa Railway con PIN, registro privado del anfitrión y cuatro invitados máximos; no utiliza CASA360. El servidor TURN todavía **NO está activado** porque faltan credenciales de un proveedor. No debe confundirse una prueba de CI verde con vídeo verificado entre redes físicas.

[Manual actualizado de redes remotas y TURN](remote/README.md) · [Auditoría técnica 1.7](docs/NEXUS_1_7_AUDIT.md).

---


# CINEMA ZERO NEXUS 1.5.0 — CANDIDATA

Esta versión amplía NEXUS 1.4.0 con conversión local MP4 H.264/AAC para MKV/MPEG-TS, captura opcional del audio que Android permite retransmitir mediante un canal WebRTC experimental, receptor Android TV con YouTube oficial/LIVE por WebView integrado y corrección del cierre mDNS.

**Estado:** integración en revisión y pruebas CI; no significa que estén completadas las pruebas físicas. El canal de audio PCM/SCTP no es una pista RTP sincronizada, el receptor TV para YouTube/LIVE no es enteramente nativo y **no existe aún infraestructura pública STUN/TURN ni señalización inter-red operativa**. No hay promesa de extraer audio/vídeo de contenidos protegidos.

Documentación de cambios, restricciones y lista de pruebas: [Iteración 1.5 candidata](docs/NEXUS_1_5_CANDIDATE.md).

---

# CINEMA ZERO NEXUS 1.4.0

**Edición NEXUS:** películas en sala privada con WebSocket, cola compartida, Media3, YouTube oficial, Live Share LAN, Android TV y un motor de formatos ampliado.

## NEXUS 1.4 — Implementaciones y límites

- **Source Engine 2.0:** MKV/MPEG-TS por Media3 donde los códecs sean compatibles; DASH VOD sin DRM con DASH.js vendorizado en la sala web y proxy DASH firmado por fuente y URL; MP4, WebM, HLS y YouTube anteriores conservados.
- **Android Shares:** importa vídeos recibidos por Compartir o Abrir con desde otros gestores (`ACTION_SEND`, `ACTION_VIEW`, `content://`), copia cancelable, revisión de espacio y metadatos reales de pistas.
- **Receptores:** anuncian pistas/capacidades como indicios, no como garantía ni conversión automática. Cuando MKV/TS no puede verse en web, se informa que requiere receptor Media3/alternativa MP4.
- **Sincronía NEXUS:** comandos idempotentes y revisión de fuente para evitar que reintentos de red desplacen el vídeo dos veces.
- **Room Studio:** el anfitrión puede expulsar invitados conectados: revocación de su cookie y conexiones LIVE, cierre de WebSocket y bloqueo de la IP LAN durante 10 minutos (no es un veto permanente si cambia de IP).
- **Diseño renovado:** estilo cinematográfico oscuro, interfaz responsive para móviles/tablets, TV con D-pad y modo diagnóstico que explica fallos de códec/red.
- **Android 16 / API 36:** `targetSdk 36`, `minSdk 26`, `versionName 1.4.0`, `versionCode 14`.
- **Distribución:** APK de pruebas firmada en CI como antes; variante Release no depurable y **sin firma** por defecto. El workflow `sign-release.yml` requiere un certificado legítimo en secretos protegidos para generar una APK Release instalable.

**No implementado / no demostrado:** remux/transcodificación automática, reproducción remota entre redes con STUN/TURN, audio interno de otras apps inyectado a WebRTC, expulsión permanente entre redes o cambios de IP, YouTube y WebRTC en reproductor nativo TV, compatibilidad física de todos los formatos. Nunca se deben tratar como completados.

Documentación detallada: [NEXUS 1.4 — arquitectura, cambios, seguridad, pruebas e instalación](docs/NEXUS_1_4.md).

## Base anterior: CINEMA ZERO 1.3 — Experiencia multidispositivo

## NUEVO 1.3 — Bloque 10: móvil · tablet · Android TV

- **Android TV nativo sin navegador:** la APK tiene un lanzador de TV y pantalla con D-pad, foco visible, acceso mediante PIN, descubrimiento de salas locales por mDNS y reproductor Media3 con MP4/WebM/HLS.
- **Tablets:** distribución más estrecha y cómoda en la aplicación anfitriona, y botón para abrir el receptor nativo. La sala web adapta los controles a pantallas intermedias.
- **Web de invitados:** nuevo botón **Vista TV**, navegación direccional para mandos/teclados (sin secuestrar campos de texto), botones grandes y diseño de sofá.
- **Sin perder lo anterior:** sala QR/PIN, cola, WebSocket, YouTube oficial, HLS y Live Share siguen en la aplicación y la web.
- **Límites reales:** el receptor TV **nativo** todavía no integra reproducción YouTube ni WebRTC Live Share. No se prometen esas fuentes en televisores sin navegador compatible.
- **Privacidad:** mDNS está desactivado por defecto. El anfitrión debe pulsar **Hacer visible para TV (5 min)**; durante ese intervalo se publica el identificador de ruta (no el PIN). Úsala solo en una Wi-Fi confiable.
- **Guía y checklist:** [docs/MULTIDEVICE_1_3.md](docs/MULTIDEVICE_1_3.md).



## 📲 Descargar la APK directamente — sin ZIP

Para instalar CINEMA ZERO en Android, entra en:

**[Última versión de la APK (GitHub Releases)](https://github.com/musin04/CINEMA_ZERO/releases)**

Dentro de **Assets**, pulsa `CINEMA-ZERO-vX.Y.Z.apk`. El archivo se descarga directamente en formato `.apk`: no hay que extraer ningún ZIP.

Después de cada compilación verde de `main`, el workflow `.github/workflows/release-apk.yml` publica una **beta Debug por commit**, con SHA-256, informe de calidad y procedencia. No sobrescribe versiones anteriores ni se marca como Release estable. El artifact de GitHub Actions seguirá disponible en ZIP para depuración, pero **no es necesario utilizarlo para instalar la app**.

**Ten en cuenta:**
- El repositorio es privado: en el teléfono debes iniciar sesión en GitHub con una cuenta autorizada.
- Por ahora la APK es **debug**, firmada durante GitHub Actions: una compilación nueva puede usar una firma diferente, y Android puede solicitar desinstalar la versión anterior antes de instalarla (con pérdida de sus ajustes locales). La distribución profesional requerirá una clave estable de firma protegida como secreto.
- Instala únicamente APKs que procedan de tu repositorio y activa el permiso de instalación desde esa fuente solo cuando Android lo solicite.
- Consulta `/releases` para las betas por commit. Las versiones históricas pueden ser Debug incluso si aparecen como últimas. No se declara una versión estable firmada hasta completar la verificación física.


Prototipo Android para ver **un vídeo MP4 juntos por Wi-Fi local**, con una sola APK instalada en el **anfitrión**. Los invitados entran desde su navegador escaneando el **QR**, aunque no dispongan de datos móviles ni de acceso a Internet.

 > **ESTADO:** prototipo experimental. Las pruebas HTTP se ejecutan en GitHub Actions y la APK se compila allí; las pruebas reales entre dos teléfonos, hotspot y códecs siguen siendo necesarias. La disponibilidad de un APK debe comprobarse en Actions → Artifacts.

## Qué funciona en el diseño del MVP

- Anfitrión Android 8.0+ (NEXUS usa target Android 16, API 36).
- Una misma red Wi-Fi o el punto de acceso Wi-Fi del anfitrión.
- Importación de vídeo MP4 del teléfono (copia temporal hasta 1,5 GB).
- **Demostración offline incluida**: botón para cargar un MP4 de muestra sin descargas ni Internet.
- URL **HTTPS directa a MP4 o HLS .m3u8** (proxy del anfitrión); URL pública de **YouTube** (reproducción oficial independiente, con Internet compartido por hotspot).
- Vídeo y sonido en el navegador invitado, si el dispositivo admite el códec.
- QR de acceso privado generado en el móvil, sin servicios de terceros.
- **Compartir invitación** mediante el menú Android; solo el anfitrión instala la APK.
- **Unirme**: cada invitado puede iniciar su reproducción sin reiniciar la posición de toda la sala.
- Controles compartidos: reproducir, pausar, avanzar/retroceder 10 s y saltar a otra posición.
- Modo cine ampliado con controles siempre visibles, indicador de conexión y tiempo de respuesta local.
- Sincronización aproximada por sondeo cada 900 ms con corrección de desfases >1,15 s. **No equivale a sincronía perfecta al milisegundo**.
- Servicio Android en primer plano para que el servidor local siga activo aunque cambies a Chrome; ahora con acción **Detener** desde la notificación.
- Acceso protegido por un token aleatorio de 160 bits, distinto en cada sesión; peticiones de control limitadas al mismo origen y con cabecera anti-CSRF.
- Cabeceras de protección CSP, `Permissions-Policy` y `X-Frame-Options`; ninguna librería web externa.

## NUEVO 1.2 — 08 Live Share + 09 diagnóstico

### LIVE SHARE, pantalla Android en Wi-Fi
- Arranca primero una sala privada y pulsa **Compartir mi pantalla · LIVE** en la APK del anfitrión. Android solicita consentimiento **por cada nueva sesión** de MediaProjection.
- Selecciona calidad **480p/15 FPS (700 kb/s), 720p/24 FPS (1.800 kb/s) o 1080p/30 FPS (3.500 kb/s)**. Son perfiles máximos u objetivos, no un resultado medido o garantizado.
- Hasta **cuatro invitados WebRTC** simultáneos con señalización por el servidor LAN **HTTP del propio anfitrión**. No necesita STUN, TURN, nube o servidor de pago: solo se intercambian candidatos ICE locales. Algunos routers/hotspots con aislamiento AP pueden impedir la conexión WebRTC.
- En el navegador invitado aparece **Ver pantalla en directo** solo cuando hay proyección activa. Mantiene el QR/PIN y los permisos existentes de la sala. El botón **Salir del directo** no finaliza la retransmisión para otras personas.
- **Audio:** retransmisión opcional del **micrófono** del anfitrión (requiere RECORD_AUDIO). No se ha conectado AudioPlaybackCapture para audio interno de terceros, y no se prometen audio protegido ni contenidos marcados con FLAG_SECURE.
- Detener Live Share **no detiene la sala de vídeos**. Detener la sala también detiene la captura; la notificación Android indica que está retransmitiendo y permite cortar el servicio.
- La conexión es por HTTP/WebRTC en la Wi-Fi de confianza. Nunca reutilizar el token de captura, activar sin consentimiento o retransmitir aplicaciones que prohíben la captura.

### Modo técnico de calidad
- Pulsa **⚙ Diagnóstico técnico** en el navegador de la sala; está oculto normalmente.
- Muestra fuente, dimensiones decodificadas, FPS estimados, frames perdidos (si Chrome lo permite), duración del búfer, bitrate del nivel HLS, transporte HTTP/WebSocket, RTT, estado y revisión, además de estadísticas WebRTC cuando esté conectado.
- Los datos imposibles de medir aparecen como **—**; los niveles HLS no son mediciones reales de tráfico ni se inventan FPS de YouTube.
- No sustituye las pruebas reales en dos móviles: también debe verificarse giro de pantalla, desconexión, cambio de hotspot, bloqueo de audio, cese de proyección desde Android y compatibilidad de códecs.
- Diseño detallado: [docs/LIVE_SHARE_1_2.md](docs/LIVE_SHARE_1_2.md).

## NUEVO 1.1 — Cola inteligente y sincronización WebSocket

### 06. Cola de reproducción compartida

- **Lista ordenada de hasta 24 vídeos** por sala, con un elemento activo y títulos personalizables.
- El anfitrión puede añadir enlaces públicos de **YouTube (mediante reproductor oficial), MP4, WebM y HLS .m3u8**, subir/bajar elementos, eliminar contenidos y activar/desactivar el avance automático.
- El **primer archivo local importado** permanece disponible en la cola. En esta versión los elementos adicionales se incorporan mediante **URLs HTTPS** desde la consola del anfitrión en la sala web; todavía no hay importación de varios archivos locales a la cola.
- Al finalizar una película o Short se selecciona automáticamente **el siguiente** solo si la cola tiene elementos pendientes y el autoavance está activo. **Nunca vuelve al primero en un bucle infinito.**
- «Siguiente ▶» y «◀ Anterior» son controles exclusivos del anfitrión y reestablecen la posición del nuevo vídeo a 00:00.
- El servidor mantiene **sourceEpoch**, **queueRevision** y **revision**. Un aviso de finalización de la película anterior no puede hacer saltar la siguiente.
- El QR, PIN, participantes y sesión permanecen constantes mientras cambia el vídeo; la interfaz reconstruye solo el reproductor que corresponda a la nueva fuente.
- YouTube utiliza su IFrame API oficial sin extraer sus vídeos. Al cambiar a un nuevo vídeo, Chrome/YouTube puede requerir **volver a tocar Activar** para autorizar sonido, una limitación del navegador.

### 07. Estado WebSocket y recuperación de precisión

- Nuevo endpoint **ws://HOST:8765/ws/TOKEN** (protocolo RFC 6455) que publica instantáneamente los cambios de estado/revisión y envía muestras de reproducción mientras el reloj avanza.
- Acceso WebSocket **solo con la cookie de sesión obtenida después de introducir el PIN**, y **Origin** de la propia sala. Es un canal **de solo lectura**: las órdenes continúan requiriendo HTTP, permisos y la clave privada del anfitrión.
- Hasta **8 WebSockets simultáneos**; quienes no puedan conectar conservan el **polling HTTP**. El servidor reserva hilos para las peticiones HTTP y puede atender más participantes por esa vía.
- El cliente mide el **RTT** de los mensajes de eco WebSocket y compensa de forma limitada el retraso de red; usa correcciones suaves de velocidad (±5 %) para desajustes pequeños y saltos para desajustes grandes, evitando recargar continuamente el búfer.
- Reconexión exponencial y transición automática al polling si se pierde el Wi-Fi, el navegador suspende el WebSocket o se supera el límite de conexiones.
- Al entrar tarde, el móvil recupera la fuente activa, la posición compartida, la lista de reproducción y su estado mediante el servidor. Cada navegador todavía puede requerir una pulsación de activación de audio/vídeo.
- La conexión sigue siendo por **Wi-Fi local y HTTP/WS sin TLS**; no es un servidor en Internet ni necesita suscripciones o pagos.
- **No se garantiza sincronización exacta por milisegundos:** hay buffering, decodificación, políticas de autoplay y retraso de red variables. Se busca reducir la desviación y evitar bloqueos.

### Cómo probar la cola

1. Instala `CINEMA-ZERO-v1.1.0.apk`, crea una sala y abre «ENTRAR COMO ANFITRIÓN».
2. En **Próximos vídeos**, añade dos URLs directas HTTPS o vídeos YouTube incrustables.
3. Escanea el mismo QR en el segundo teléfono; comprueba que ambos muestran la lista en el mismo orden.
4. Usa «Siguiente ▶» desde el anfitrión; ambos deberían cargar la nueva fuente sin salir de la sala.
5. Deja finalizar un vídeo corto con otro posterior en cola. Debe avanzarse **una sola vez**. El último debe detenerse sin reiniciarse.
6. Desconecta y vuelve a conectar el Wi-Fi del invitado: debe aparecer primero el modo HTTP de respaldo si no hay WebSocket y después recuperarse la sincronización. Si Chrome bloquea el sonido, pulsa **Activar** en ese móvil.

### Pruebas automatizadas
- `RoomQueueTest`: entradas, títulos, orden, límites, fuente activa, repetición explícita, última película, END atrasado y cambio automático.
- `RoomWebSocketTest`: handshake SHA-1 RFC 6455 con un socket TCP real, Origin, cookie PIN, envío de estados, cola modificada y RTT ping/pong.
- `RoomHttpServerSmokeTest`: permisos de anfitrión para crear/saltar cola, YouTube nunca se retransmite como archivo, retorno a MP4 con rangos HTTP.
- `player-ui.test.cjs`: montaje de cola, permisos, cambio MP4 → YouTube, recepción simulada WebSocket, recuperación HTTP, controles y fin de vídeo.
- GitHub Actions: pruebas JVM/Node y compilación Android 15 (compile API 36) con publicación directa de la APK en Releases.

## NUEVO 1.0 — SUBTÍTULOS, AUDIO Y SALAS INTELIGENTES

### 04 · Subtítulos y pistas en Vista previa PRO (Android Media3)

- **Seleccionar audio** entre pistas disponibles realmente en el archivo/HLS/DASH; opción automática y elección manual.
- **Seleccionar subtítulos internos** por pista (si existen) o apagarlos.
- **Cargar subtítulos externos SRT o WebVTT** con el selector de archivos Android. Se acepta hasta 2 MB y se procesan de forma limitada y sin acceder a toda la memoria del teléfono.
- **Sincronizar subtítulos externos en tiempo real:** ajuste entre −10 y +10 segundos, con botones de ±250 ms y restablecimiento, sin reiniciar el vídeo. Un valor positivo los retrasa.
- **Tamaño y posición:** seis tamaños de texto y cuatro alturas; los subtítulos internos de Media3 admiten ajustes de presentación.
- **Calidad de vídeo:** elegir pista concreta disponible o Auto. No se prometen 1080p/4K cuando la fuente solo trae una calidad.
- La sincronización de subtítulos externos se realiza **en el anfitrión dentro del reproductor Media3**. En esta versión no se distribuye ese fichero a los navegadores invitados ni se pueden controlar subtítulos oficiales de YouTube desde CINEMA ZERO.

### 05 · Salas inteligentes privadas por Wi-Fi

- Nombre de sala personalizado en el anfitrión.
- QR de acceso sin escribir IP ni puerto manualmente.
- **PIN de 6 cifras adicional al token aleatorio de 160 bits del enlace**: el QR lleva el PIN en el fragmento, pero **jamás incluye la clave del anfitrión**.
- Sesión de invitado con cookie aleatoria y HttpOnly, caducidad renovable de tres horas. Los ficheros multimedia, los estados y los segmentos HLS no se entregan a navegadores que no hayan entrado con PIN.
- **Lista de participantes**: nombre visible, estado de carga, preparado, reproduciendo, bloqueado o error. Presencia efímera (expira a los 15 segundos).
- **Permisos reales de servidor**: por defecto solo el anfitrión puede mandar comandos compartidos. El anfitrión puede activar/desactivar los controles de invitados. Los visitantes siguen pudiendo autorizar Play localmente.
- **Reconexión automática** por sondeo del estado del servidor. El navegador reutiliza su código y su identificador de participante durante la sesión.
- El anfitrión debe entrar mediante **«ENTRAR COMO ANFITRIÓN»** en la app. El QR y «Copiar enlace privado» son para invitados.
- Los controles de audio, subtítulos externos y calidad en el Media3 del anfitrión no alteran las pistas de los demás móviles; cada dispositivo tiene sus propias capacidades de reproducción.

**Límites de seguridad:** HTTP sin cifrar dentro de una red local confiable: el QR contiene una credencial de entrada y no debe publicarse. Un PIN no sustituye el token del enlace y no evita que un invitado autorizado comparta el QR. No hay servidor en Internet, cuentas, servicios de pago ni descubrimiento mDNS para localizar una sala solo escribiendo el PIN.

### Pruebas
- JDK: parser SRT/WebVTT, desplazamiento ±250 ms, límite 2MB; PIN, cookies, intentos fallidos; HTTP, permisos de anfitrión y cabeceras MIME/rangos.
- Node: entrada mediante QR, rechazo de PIN incorrecto, control restringido y permisos, reconexión, reproductor y fin de vídeo.
- CI Android: compilación de Media3 + APK directa en Releases.
- Pendiente de comprobar visualmente en dispositivos reales: subtítulos multipista, rotación, visualización y funcionamiento de los controles en dos teléfonos.

## NUEVO 0.9.0 — Diseño Studio, Reproductor PRO 2.0 y Media3

### Motor Android nativo
Se añade **Vista previa PRO · Media3**, un reproductor Android independiente basado en **AndroidX Media3/ExoPlayer 1.11.1**, con módulos HLS y DASH. Es un reproductor real, no un simple cambio visual del navegador.

- Admite intentar reproducir archivos **MP4/M4V/MOV, WebM, MKV y MPEG-TS** importados al móvil, y enlaces HTTPS directos **MP4, WebM, MKV, TS, HLS (.m3u8) y MPEG-DASH (.mpd)**.
- La compatibilidad depende tanto del **contenedor** como de los **códecs** y los decodificadores del teléfono. No se garantiza que todos los MKV, HEVC, AV1, DTS, etc. funcionen.
- Interfaz cinematográfica propia, con controles Play/Pausa, saltos **5/10/30 segundos**, velocidad, control de calidad adaptativa cuando hay pistas alternativas, pantalla completa nativa, **Encajar/Rellenar**, bloqueo táctil y reproducción finalizada sin bucle.
- El reproductor muestra el tamaño de vídeo que comunica Media3 y errores de códec/decodificación. No escala artificialmente el contenido a HD.
- No se usa Media3 para extraer YouTube: YouTube mantiene su **reproductor oficial** en la sala web.

### Sala invitada: compatibilidad independiente
**Media3 en el anfitrión NO convierte archivos para el navegador invitado.**

| Fuente | Previsualización Android Media3 | Invitado por QR |
| --- | --- | --- |
| MP4 (códecs compatibles) | Sí | Candidato HTML5 |
| WebM (códecs compatibles) | Sí | Candidato HTML5; MIME `video/webm` |
| MKV | Sí | No habilitado: necesita remux/transcodificación |
| MPEG-TS | Sí | No habilitado: necesita conversión compatible |
| HLS sin DRM | Sí | Sí, con el relay HLS existente |
| MPEG-DASH sin DRM | Sí | No habilitado en navegador invitado |
| YouTube público incrustable | Reproductor oficial aparte | Reproductor oficial, Internet compartido |

Se bloquea iniciar una sala QR con MKV, TS o DASH, porque no están implementados para el navegador invitado. Se muestra el motivo y se ofrece la **Vista previa PRO** para Android.

### Interfaz web
- Sala con paleta oscura más uniforme, animaciones discretas y reducción del ruido visual.
- Saltos compartidos configurables **±5, ±10 y ±30 segundos**.
- Mantiene los controles de sala, bloqueo, fijación, adaptación vertical/horizontal y finalización explícita. YouTube conserva su branding y políticas.

### Verificación
GitHub Actions compila el APK y ejecuta pruebas de clasificación de formatos, headers WebM, byte ranges, controles web, sincronización y fin de vídeo. La reproducción real de cada codec, la orientación y la experiencia en dos teléfonos requieren pruebas físicas.

Consulta `docs/MEDIA3_0_9.md` para el alcance, los casos de prueba y los límites.

## ACTUALIZACIÓN 0.8.0 — Termina y se detiene, sin bucles

**Fallo de 0.7:** cuando un Short o un vídeo acababa, el servidor mantenía el reloj en marcha. El cliente intentaba saltar a una posición imposible (más allá de la duración) y ciertos reproductores regresaban a los primeros segundos una y otra vez.

### Comportamiento nuevo
- La sala tiene un estado explícito `ended` independiente de `playing`, y el tiempo se congela al final.
- YouTube informa el estado oficial `onStateChange(ENDED=0)`; MP4 y HLS utilizan el evento nativo `ended`.
- Se detecta también el final al sobrepasar la duración conocida, por si YouTube no emitiera el evento en un navegador.
- La orden `end` se acepta **solo para la revisión actual** del reloj compartido; los eventos atrasados después de una repetición no pueden detenerla.
- Los participantes reciben el estado **Vídeo finalizado** y jamás vuelven a reproducir solos. El botón pasa a **↺ Reproducir de nuevo**, una acción explícita que reinicia el reloj desde 00:00 para todos.
- Se evita enviar `seekTo(duration)` una y otra vez al reproductor, que podía reiniciar los primeros segundos de algunos Shorts.
- La reproducción original MP4/HLS y los controles de pausa/avance se mantienen. Si un usuario arrastra la línea de tiempo a una posición anterior, la sala sale del estado finalizado.

### Pruebas
- JVM: finalización idempotente, reloj detenido, `replay`, rechazo de finales atrasados, controlador HTTP.
- Node: YouTube ENDED, vídeo corto sin bucles, MP4 `ended`, repetición manual, evento final atrasado y regresiones de los controles.
- **Pendiente de validar físicamente:** fin natural de un Short y de un vídeo largo en dos teléfonos, seguidos de un replay manual. Una compilación verde no sustituye esta prueba.

## ACTUALIZACIÓN 0.7.0 — Primera reproducción fiable y diagnóstico real

### Por qué 0.6 podía fallar
YouTube y Chrome pueden bloquear llamadas a reproducir con sonido hasta que **cada navegador reciba un gesto real de ese usuario**. La orden «reproducir todos» enviada por el anfitrión no concede esos permisos. La versión anterior también podía declarar «reproduciendo» basándose en el estado de la sala, sin comprobar el estado real de cada reproductor.

### Nuevo flujo: cada móvil se prepara una vez
1. El anfitrión y los invitados abren su enlace; esperan a que cargue el vídeo.
2. **Cada móvil pulsa «Preparar vídeo y sonido» en su propia pantalla**. Si el navegador confirma que reproduce, CINEMA ZERO recuerda que está preparado. Si la sala todavía estaba pausada, ese primer inicio se detiene sin ordenar reproducir a nadie más.
3. Una vez preparados, pulsa **Reproducir** en uno de los dispositivos para empezar la sesión compartida.
4. Si YouTube o Chrome bloquean la reproducción en un móvil, la interfaz **no declara éxito falso**: muestra «Activar aquí» en ese móvil. Tócalo para autorizarlo. No es posible imponer a distancia autoplay con sonido si el navegador lo deniega.
5. El estado de la sala ahora indica **conectados y reproduciendo de verdad**. Los clientes se registran con IDs aleatorios efímeros, estados transitorios y expiración a los 15 segundos; no se almacenan cuentas ni direcciones IP de participantes.

### Subtítulos de YouTube
Se solicita `cc_load_policy=0` y se muestra una explicación y un enlace a los ajustes oficiales. **Esto no impone el apagado de subtítulos**: YouTube prioriza las preferencias personales y su IFrame API no ofrece un método oficial universal para forzarlos a desaparecer. Se preserva el acceso a sus funciones.

### Modo cine más discreto
Se elimina la pestaña de controles de ancho completo situada bajo el vídeo y se sustituye por un **pequeño botón «⋯» en la esquina superior**, fuera del marco del reproductor YouTube. El botón revela/oculta los controles. El vídeo se adapta a la orientación y el tamaño de pantalla; siguen disponibles Fijar y Bloquear. Los controles no se superponen al vídeo de YouTube.

### Cambios de seguridad y robustez
- El tiempo común se mantiene en el servidor: Play/Pausa de teléfonos atrasados **ya no reinician** el tiempo de todos.
- Endpoint de presencia con token, cabecera anti-CSRF, comprobación de origen, entrada limitada, TTL de 15 segundos y máximo de 32 clientes.
- Pruebas automatizadas del primer inicio, del bloqueo de YouTube, de la reactivación, de tiempos compartidos y de presencia auténtica.

**Validación física pendiente:** dos navegadores móviles, permisos de autoplay y estado de los subtítulos. Una CI verde solo valida pruebas de código y compilación Android.

## NUEVO en 0.6.0 IMMERSIVE — pantalla adaptable y controles ocultables

- Al pulsar **⛶ Modo cine** el vídeo se extiende automáticamente a todo el espacio del navegador; funciona en **vertical, horizontal, móviles y escritorio**, con `100dvh`, flexbox y `object-fit:contain`.
- Entra en modo cine **sin iconos ni barras de control sobre el vídeo**: el panel se oculta por defecto y, al mostrarse, **se coloca debajo del reproductor**, nunca encima del iframe de YouTube.
- Queda una **pestaña inferior discreta** («Toca para controles»). Tócala para desplegar la barra; se oculta sola tras 3,5 segundos de inactividad.
- En MP4/HLS también puedes **tocar el propio vídeo** para mostrar u ocultar el panel. Para YouTube, la pestaña inferior es necesaria porque el iframe es de otro origen y Chrome no entrega sus toques a CINEMA ZERO.
- **◎ Fijar** mantiene los controles abiertos; **▣ Bloquear** los oculta y evita aperturas accidentales hasta tocar la pestaña de desbloqueo; **✕ Salir** devuelve al modo normal.
- Los vídeos MP4/HLS tienen además **▣ Encajar / ▧ Rellenar**: el primer modo conserva la imagen sin recortes; el segundo llena el área visible con el posible recorte de bordes. YouTube conserva su relación de aspecto y nunca se recorta o tapa el iframe.
- Si el navegador permite `Element.requestFullscreen()`, se solicita pantalla completa de CINEMA ZERO; **si no**, entra en un modo inmersivo CSS que ocupa toda el área web disponible. En URL HTTP de red local el navegador puede seguir mostrando su barra de direcciones o la barra del sistema, porque no podemos ocultarlas desde una web sin sus permisos.
- La resolución de vídeo **no se convierte** ni aumenta artificialmente. La adaptación es visual, sin deformación: calidad máxima según origen y pantalla.

### Prueba recomendada: 4 orientaciones
1. Instala la versión `0.6.0` de la ejecución verde de `main` y abre el enlace QR.
2. Pulsa **⛶ Modo cine**: deben desaparecer los controles; solo queda la discreta pestaña del borde inferior.
3. Toca la pestaña: se despliega la barra. Sin tocar nada, verifica que desaparece a los ~3,5 segundos.
4. Pulsa **Fijar** para que la barra no desaparezca; luego **Bloquear** para ocultarla y exigir tocar la pestaña para recuperarla.
5. Gira el dispositivo en vertical/horizontal y confirma que el vídeo se adapta, sin deformarse, con el panel contraído o abierto.
6. Comprueba que funciona igual en YouTube (a través de hotspot con Internet), MP4 local y HLS compatible. Solo MP4/HLS admiten la opción de rellenar con recorte.
7. Si pulsar pantalla completa no oculta la barra del sistema Android, es una limitación del navegador en HTTP local; **no debe aparecer ningún botón de YouTube encima del vídeo creado por CINEMA ZERO**.

Las pruebas de UI simuladas en Node son una red de seguridad, no equivalen a verificar físicamente todos los navegadores. La política de YouTube obliga a respetar su branding, avisos, anuncios y funcionalidad.

## NUEVO en 0.5.0 STUDIO — interfaz profesional y modo cine

- Reproductor completamente rediseñado: interfaz oscura de alto contraste, barra de progreso, botones claros, controles de sonido **local**, estado de sala, latencia medida y calidad cuando la fuente la permite.
- Salas YouTube con `controls=0`, `fs=0` y `playsinline=1` en el **reproductor oficial**. Esto evita mostrar su barra de controles habitual y su botón de fullscreen; no elimina marcas, anuncios, avisos u otros elementos de YouTube.
- **Modo cine**: pantalla ampliada administrada por CINEMA ZERO, sin entrar al fullscreen interno del iframe de YouTube. Mantiene Reproducir, Pausa, ±10 s, Sonido, Sincronizar y Volver. Por HTTP local se usa CSS fullscreen-like (puede permanecer visible la barra del navegador); en contextos seguros se intenta la Fullscreen API sobre la tarjeta completa, nunca solo el iframe.
- **Acceso rápido al modo cine** y botón de vuelta accesible en vertical y horizontal. No hace falta perder controles para ver el vídeo más grande.
- **Se corrige el retroceso accidental:** si otro dispositivo ya está reproduciendo, pulsar Reproducir para unirse no vuelve a poner la sala a 00:00.
- Interfaz Android renovada con panel de bienvenida, reconocimiento de YouTube/HLS/HTTPS, información sobre el tipo de conexión y botón para cargar un ejemplo YouTube.
- Pruebas de lógica de reproductor en Node VM (sin navegación real), detección de regresiones MP4/HLS, controles YouTube y modo cine; pruebas JVM y compilación Android continúan en GitHub Actions.

### Prueba en tu realme
1. Instala la APK `CINEMA-ZERO-APK` de la última ejecución verde de **main**.
2. Activa datos móviles y hotspot si utilizas YouTube. Conecta el móvil invitado y verifica que `youtube.com` funciona desde su Chrome.
3. Pulsa «Cargar ejemplo oficial de YouTube», inicia la sala y abre el QR.
4. En el navegador invitado pulsa «Reproducir» y «⛶ Modo cine». Comprueba que **los controles de CINEMA ZERO permanecen al pie del vídeo**.
5. Usa Volver, Pausar, +10 s, −10 s, Silenciar y Sincronizar. Comprueba que entrar tarde en la sala no reinicia a los demás.
6. Repite con MP4 local y HLS para descartar regresiones.

**Limitación:** YouTube decide qué elementos de su reproductor y qué funciones puede mostrar, y puede cambiarlo sin aviso. Algunos vídeos no admiten incrustación. No retiramos ni bloqueamos anuncios, marca ni salvaguardas de la plataforma. No hay captura universal de otras aplicaciones en 0.5.0.

## NUEVO en 0.4.0: salas YouTube con reproductor oficial

Pega un enlace de un vídeo de YouTube: `https://www.youtube.com/watch?v=M7lc1UVf-VE` (vídeo de ejemplo de la documentación oficial). El sistema reconoce además enlaces `youtu.be`, `/shorts/` y `/live/` y abre el **YouTube IFrame Player API**, que controla reproducción, pausa y saltos mediante la sala local.

### Requisito fundamental
**Un invitado sin datos móviles propios sí puede participar, pero debe tener Internet a través del punto de acceso del anfitrión.** Si no consigue abrir `youtube.com` usando esa Wi-Fi, tampoco podrá reproducir YouTube en CINEMA ZERO.

- A diferencia de MP4/HLS, **los vídeos de YouTube NO pasan por el proxy local**; YouTube sirve el contenido directamente a cada navegador.
- La sincronización Play/Pause/Seek viaja por la red local de CINEMA ZERO; puede existir desfase según conexión y buffering.
- El reproductor oficial conserva controles, restricciones, anuncios y decisiones de calidad de YouTube. No es un descargador ni un sistema offline.
- Algunos vídeos no permiten inserción (errores 101/150), son privados (100) o fallan por identificación del reproductor (153). CINEMA ZERO muestra una explicación.
- No se requiere una clave de Google Cloud para el IFrame Player de vídeos públicos, pero el servicio de YouTube puede aplicar restricciones.

### Compartir directamente desde YouTube
En la aplicación YouTube, abre un vídeo compatible → pulsa **Compartir** → elige **CINEMA ZERO PRO**. El enlace se rellena automáticamente en la APK. Después inicia tu sala. Esta opción no descarga ni copia el vídeo.

### Cómo usarlo
1. Activa **datos móviles** y un **punto de acceso Wi-Fi con Internet compartido** en tu realme.
2. Conecta el otro teléfono a ese hotspot. Comprueba en su Chrome que puede abrir **youtube.com**; no necesita SIM ni datos propios.
3. En CINEMA ZERO pega `https://www.youtube.com/watch?v=M7lc1UVf-VE`, pulsa **INICIAR EMISIÓN** y escanea el QR en ambos navegadores.
4. Pulsa **Entrar al cine** y después **Reproducir para todos**. Usa los controles de CINEMA ZERO para sincronizar; los controles internos de YouTube pueden modificar solo el reproductor local.
5. Prueba pausa, saltos y pantalla completa en ambos equipos.

**Privacidad:** al reproducir YouTube, cada dispositivo conecta con Google/YouTube y se aplican las políticas de privacidad y tratamiento de datos de esos servicios. CINEMA ZERO no solicita credenciales de YouTube.

Documentación oficial: https://developers.google.com/youtube/iframe_api_reference y https://developers.google.com/youtube/terms/developer-policies

## Novedades de 0.3.0 PRO

- **Diseño cinematográfico** de la app anfitriona, icono propio, tarjetas, jerarquía visual, estados claros e invitación con QR.
- **Sala web rediseñada** para móviles: pantalla de entrada, controles compactos, calidad adaptativa, resolución real, pantalla completa y estado de sincronización.
- **HLS sin DRM**: pega la URL HTTPS directa de un manifiesto `.m3u8`. La APK obtiene la playlist, reescribe las rutas y retransmite segmentos al navegador del invitado mediante la red local.
- **hls.js incorporado en la APK**: funciona desde Chrome Android sin que el invitado tenga Internet exterior. El módulo se obtiene desde npm durante la compilación y se empaqueta localmente.
- **Selección de calidad HLS** automática o entre las resoluciones anunciadas por la fuente. Esto no reescala artificialmente a HD.
- **Enlaces firmados de segmentos** y validación de direcciones HTTPS públicas para reducir abusos del proxy.
- **Pruebas JVM HLS**: playlist maestra, URIs relativas, query firmada, rechazo de cifrado, enlaces manipulados y direcciones IP privadas.
- El servicio de pantalla compartida con MediaProjection **NO está implementado**: se encuentra en la planificación de `docs/LIVE_SHARE_DESIGN.md`.

## Prueba online HLS

Ejemplo de vídeo público de demostración (requiere que **el anfitrión** tenga Internet):

```text
https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8
```

Abre CINEMA ZERO → pega ese enlace en la caja online → activa hotspot Wi-Fi → inicia la sala → conecta el móvil invitado a la Wi-Fi local → escanea el QR → pulsa **Entrar al cine**. Si Android advierte que la Wi-Fi no tiene Internet, el invitado debe conservar la conexión. El servidor origen puede cambiar con el tiempo y el acceso debe comprobarse en la prueba real.

HLS tiene segmentos, playlists y rendiciones; la disponibilidad efectiva, el audio y la resolución dependen del origen y del navegador. El host puede consumir más datos por cada invitado, porque el relay no reutiliza automáticamente segmentos entre participantes. Para detalles técnicos y límites, consulta `docs/HLS_0_3.md`.

## Qué NO hace

- No comparte automáticamente la pantalla ni el sonido de cualquier aplicación; LIVE SHARE sigue pendiente.
- No retransmite, descarga ni sirve archivos de YouTube desde el anfitrión. El modo YouTube utiliza un reproductor oficial en **cada dispositivo** y exige conectividad exterior. No es compatible con Netflix/Disney+/DRM.
- No convierte un enlace de YouTube en un MP4 descargable. No evita suscripciones ni derechos de autor.
- No crea Internet gratis ni impide que un hotspot normal pueda compartir Internet por sí mismo.
- No garantiza que todos los móviles tengan los mismos códecs; recomendable MP4 H.264 + AAC.
- No permite funcionar a distancia: los invitados deben estar en la red local del anfitrión.
- No incluye TLS/HTTPS entre dispositivos; **usa solo redes Wi-Fi de confianza** y no compartas el enlace fuera de casa.

## Cómo conseguir una APK sin pagar: GitHub Actions

Este repositorio incluye un workflow que compila Android y publica un `app-debug.apk` instalable en **Actions → última ejecución → Artifacts → CINEMA-ZERO-APK**.

### Opción A — subir desde Windows 11 con PowerShell

1. Extrae el ZIP en una carpeta de Windows.
2. Instala `git` y `gh` (GitHub CLI), inicia sesión con `gh auth login`.
3. Abre PowerShell dentro de la carpeta `CINEMA_ZERO`, donde está `settings.gradle`.
4. Ejecuta:

```powershell
git init -b main
git add .
git commit -m "CINEMA ZERO MVP"
gh repo create CINEMA_ZERO --private --source . --remote origin --push
```

5. Abre el repositorio en GitHub y entra en **Actions**; verás «CINEMA ZERO | Android CI» (también puedes elegir `Run workflow`).
6. Cuando finalice en verde, descarga el artefacto y dentro encontrarás `app-debug.apk`.
7. Copia la APK al Android anfitrión e instálala. Puede que Android te pida autorizar temporalmente la instalación de aplicaciones externas.

**Importante:** nunca necesitas subir tus vídeos privados al repositorio. Solo el código fuente y el MP4 de demostración incluido.

### Opción B — Android Studio en Windows

- Instala Android Studio (incluye el SDK y herramientas de compilación).
- Abre la carpeta `CINEMA_ZERO` como proyecto Gradle. Configura Gradle 8.9 si lo solicita (el proyecto no incluye el JAR del wrapper).
- Instala Android SDK Platform 35; usa JDK 17.
- En el menú: **Build → Build APK(s)**.
- APK prevista: `app/build/outputs/apk/debug/app-debug.apk`.

## Cómo hacer una primera prueba con dos móviles

1. En el móvil **anfitrión**, activa el punto de acceso Wi-Fi en Ajustes, o conecta ambos a la misma Wi-Fi.
2. El móvil invitado se conecta al hotspot o a la misma Wi-Fi. No necesita datos móviles ni instalar la APK.
3. Abre CINEMA ZERO en el anfitrión. **Pulsa «Probar vídeo de demostración (sin Internet)»** para la primera prueba, o selecciona tu propio MP4. La demo ya viene incorporada a la APK.
4. Pulsa «Iniciar sala» y espera a que aparezca el estado **EMITIENDO**, el QR y la dirección `http://DIRECCION-LOCAL:8765/room/TOKEN`.
5. En el móvil invitado, escanea el QR o abre el enlace en Chrome. Si indica «Esta Wi-Fi no tiene Internet», permanece conectado igualmente a la red local.
6. En el anfitrión pulsa «Ver sala desde este móvil»; ambos navegadores verán el mismo reproductor.
7. Pulsa **«Unirme a la sala»** en cada navegador para activar audio local y seguir la posición compartida. Los botones **«para todos»** afectan a todos los participantes.
8. Detén la sala con «Detener sala» cuando termines.

### Si el vídeo no aparece

- Verifica que los dos móviles estén realmente conectados a la **misma red local** y que el hotspot permita comunicación con el anfitrión (algunos modelos aíslan clientes).
- La dirección del anfitrión puede cambiar cuando se activa el hotspot. Copia o escanea el QR **después** de activarlo.
- Prueba primero el MP4 de demostración. Si ese funciona, el problema podría ser el códec o la URL remota.
- Para vídeos en línea pega una **URL HTTPS directa a MP4 o un manifiesto HLS .m3u8**, no la URL de una página web. El origen remoto debe permitir streaming y peticiones HTTP Range para saltos rápidos.
- Si Android restringe el servicio en segundo plano, deja CINEMA ZERO abierto y comprueba los ajustes de batería.

## Arquitectura

- `app/src/main/java/es/cinemazero/MainActivity.java`: interfaz, importación de MP4 y QR (ZXing).
- `app/src/main/java/es/cinemazero/ShareService.java`: servidor local en servicio de primer plano Android `connectedDevice`.
- `app/src/main/java/es/cinemazero/NetAddresses.java`: identificación de IPv4 local Wi-Fi/hotspot.
- `app/src/main/java/es/cinemazero/core/RoomHttpServer.java`: HTTP local ligero, video streaming y proxy remoto HTTPS, Range y JSON API.
- `app/src/main/java/es/cinemazero/core/SharedRoom.java`: estado común con reloj monotónico.
- `app/src/main/assets/watch.html`: reproductor web responsive sin dependencias externas.
- `tests/RoomHttpServerSmokeTest.java`: pruebas JVM sin Android.
- `.github/workflows/apk.yml`: compilación gratis en GitHub Actions dentro de las cuotas normales.

## Ejecutar las pruebas de servidor en Windows (JDK 17+)

```powershell
New-Item -ItemType Directory -Force .test-classes | Out-Null
javac -encoding UTF-8 -d .test-classes app/src/main/java/es/cinemazero/core/*.java tests/RoomHttpServerSmokeTest.java
java -cp .test-classes RoomHttpServerSmokeTest
```

Salida verificada:

`PASS: unauth 404, HTML, full MP4, ranges 206/416, synchronized state`

## Seguridad y límites de producción

Este proyecto es una **prueba de concepto**, no un servicio listo para distribuir masivamente. Antes de publicarlo, hay que validar permisos en Android 15/realme UI, ergonomía en móviles, reconexión Wi-Fi, funcionamiento con redes hotspot reales, compatibilidad de códecs, límites de concurrencia, comportamiento de batería y protección adicional de los enlaces locales. La sincronización depende de los navegadores y su política de autoplay. El botón Unirme separa el permiso local de reproducción de las órdenes globales. Consulta `SECURITY.md` y `docs/PRUEBAS_ANDROID.md` antes de distribuir. El servidor abre el puerto 8765 en las interfaces del dispositivo: no lo uses en Wi-Fi públicas.

Créditos: se utiliza ZXing Core 3.5.4 (licencia Apache-2.0) para generar códigos QR localmente.

### Publicación guiada en Windows con un solo script

Si no quieres escribir los comandos de Git, abre PowerShell en la carpeta `CINEMA_ZERO` y ejecuta:

```powershell
powershell -ExecutionPolicy Bypass -File .\PUBLICAR_GITHUB.ps1
```

El script comprueba Git, busca o instala GitHub CLI mediante `winget`, abre la autorización de GitHub en el navegador cuando es necesaria, crea **un repositorio privado nuevo** `CINEMA_ZERO`, sube el proyecto e indica dónde se descarga la APK tras la compilación. Por seguridad, **no modifica un repositorio remoto si ya existe** y no almacena contraseñas ni tokens propios. La instalación y autorización de GitHub CLI requieren intervención del propietario.

Si quieres que ChatGPT pueda mantener el nuevo repositorio a través de la integración GitHub, ve a https://github.com/settings/installations y concede acceso a `CINEMA_ZERO` en la instalación correspondiente. Por defecto, crear un repositorio privado no implica que las integraciones de terceros autorizadas solo para repositorios seleccionados tengan permiso para acceder a él.

### Compilación reproducible y análisis Android
El Wrapper oficial fija Gradle 8.11.1 y el SHA-256 de su distribución. Verifica su JAR antes de ejecutarlo: `node quality/verify-gradle-wrapper.cjs`. Con JDK 17 y Android SDK 36 instalados, en Windows ejecuta `./gradlew.bat :app:lintDebug :app:lintRelease :app:assembleDebug`; en Linux/macOS utiliza `./gradlew`. La CI bloquea los errores Lint sin desactivar reglas globalmente. Las APK Debug siguen siendo solo para pruebas.
