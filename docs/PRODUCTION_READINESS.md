# CINEMA PRO — criterios de madurez y publicación

Esta revisión conserva el diseño Imperial y los protocolos de sala. No implica una certificación de producción ni garantiza cero fallos.

## Puertas de aceptación
| Área | Prueba | Criterio de aceptación |
| --- | --- | --- |
| Diseño web | Chromium, 280–1920 CSS px, retrato y cine, LIVE vertical, 5/10/30 segundos | Sin recortes, superposiciones ni pérdida de controles |
| Diseño Android | Móvil estrecho y grande, fuente del sistema normal y ampliada, orientación vertical/horizontal | Texto legible, acciones accesibles, sin desplazamiento horizontal involuntario |
| Experiencia | 5 personas nuevas, sin explicación previa | Crear sala local, invitar, ver y salir; anotar tiempo y errores, no sustituir observaciones por estimaciones |
| Estabilidad | Reproducir dos horas, 20 recargas de navegador, 10 cambios de orientación y 10 reconexiones de Wi-Fi | Sin bloqueo, sala recuperable, sin reproducir contenido distinto ni exposición de credenciales |
| Recursos | Comparar el mismo vídeo, calidad, dispositivo y red durante 30 min antes/después | Registrar batería, memoria, CPU y fotogramas perdidos; investigar regresiones superiores al 10% y anotar condiciones térmicas |
| Compatibilidad | Android API 26, 30, 33, 34, 35 y 36; ARM64 y ARM32; Chrome Android/escritorio, Firefox, Safari; Android TV y Chromecast reales | Registrar por separado vídeo local, HLS, DASH, LIVE, audio, QR/PIN, teclado y mando. No declarar formatos no probados compatibles |
| Distribución | APK con firma verificada, SHA-256, versión, commit y huella del certificado | Instalar y actualizar sobre una versión anterior con la misma firma; conservar datos; no publicar Debug como Release |

## Prueba local en el Realme
1. Instalar el candidato ARM64 de Codemagic solo si la firma coincide con la versión instalada. Si no coincide, no desinstalar sin respaldar los datos.
2. Conectar un segundo dispositivo a la misma Wi-Fi. Abrir Inicio → Ver juntos, elegir un vídeo propio, crear la sala y abrir la invitación en el invitado.
3. Reproducir, pausar, saltar 5/10/30 segundos, abrir chat y cola; rotar y volver de pantalla completa. Comprobar que el invitado sin permiso no controla la sala.
4. Iniciar LIVE, cambiar orientación de la fuente, detener y volver a iniciar. Recargar el navegador y verificar el estado real.
5. Repetir los pasos tras pasar la app a segundo plano. Probar red interrumpida y recuperación.
6. Enviar capturas, modelo, versión Android, commit y pasos de reproducción de cualquier fallo. No compartir PIN, URL privada ni secreto del anfitrión en registros públicos.

## Publicación
- Codemagic manual: CINEMA PRO - Android ARM64, rama de revisión; descarga .apk, SHA256SUMS.txt y BUILD-INFO.txt. Es un candidato Debug.
- La firma Release existente requiere un almacén de claves del propietario en el entorno protegido production-signing. Nunca guardar ni enviar la clave privada por chat o repositorio.
- Antes de publicar, consolidar la rama revisada en main tras superar las puertas de aceptación, incrementar versionCode de forma coordinada con las pruebas y workflows, y conservar la firma para actualizaciones.
- Publicación remota, TURN, Cast y los resultados en dispositivos físicos requieren verificación aparte. La matriz no afirma que estos ensayos se hayan realizado.
- Uso local HTTP: red Wi-Fi de confianza; no exponer el puerto a Internet. Las sesiones privadas no equivalen a cifrado de extremo a extremo.

## Cambios de madurez de esta revisión
- Cierre de sockets HTTP aceptados, incluso pendientes o bloqueados, cuando termina la sala.
- Regresión de tres ciclos de cierre con 18 clientes reales por ciclo.
- Iluminación ambiental sin lectura repetida de fotogramas estáticos u ocultos; reinicio de muestreo solo al cambiar la fuente.
- Diagnóstico visual limitado a una actualización por segundo; eliminación de escrituras de texto redundantes.
- Estado de invitación calculado una sola vez por refresco, objetivos táctiles y navegación de teclado.
- Identificación y comprobación de integridad de APK, inclusión de reproductores offline en Release firmado.

Estado de pruebas físicas: **pendiente**. Registrar resultados reales antes de la publicación.

## Candidata de endurecimiento 2026-11-28

- Presupuesto agregado de vídeo por anfitrión, repartido al admitir espectadores y al actualizar recursos; no representa medición de batería ni límite garantizado de tráfico.
- Reconexión remota respeta un enfriamiento de 60 s tras HTTP 429 incluso al volver a la pestaña, recuperar red o pulsar reconectar. No se cambia el PIN ni se elimina la sesión por limitación temporal.
- Se desactiva Android Auto Backup y se excluye explícitamente `session.xml` de transferencias Android 12+ para evitar copiar credenciales de sala. No se modifican los datos locales de la instalación actual; no se garantiza restauración de ajustes al reinstalar.
- Ajustes responsive del visor HTTPS en anchos de 280–320 px, modo horizontal bajo y áreas seguras de pantalla completa. El estilo Imperial se conserva.
- `npm test` en `remote` incluye las cuatro suites existentes. Las comprobaciones automatizadas y físicas siguen siendo puertas distintas.

### Evidencia exigida (no ejecutada por esta modificación)

Registrar en cada prueba el SHA candidato, APK y firma, modelo/API, red, duración, resultado y evidencia redactada. Medir sesiones de 2 h con 1/2/4 espectadores y red interrumpida; comparar batería, CPU, memoria y frames perdidos con la versión anterior en el mismo dispositivo. Verificar anchos 280/320/360/412/768/1440, texto ampliado y TV con mando; probar cinco usuarios nuevos sin instrucciones. Comprobar ICE directo y relay entre dos redes y revisar gasto real del proveedor. No publicar como estable si queda una prueba crítica sin evidencia.

## Ecosystem candidate

Cinema Compass provides a local-only, evidence-based state summary, manual connection check, bounded playback stall detection and a private second-screen invitation. Its recovery first requests authoritative room state; after a repeated confirmed stall it may rebuild only the local MP4/WebM decoder once per source epoch. Explicit local recovery also supports eligible HLS/DASH/YouTube sources. No recovery changes group playback. The LAN chat preserves scroll position while reading. Cinema Moments and the production-hardening branch are consolidated. Physical, accessibility, network, energy and usability evidence remains mandatory. No new infrastructure or external telemetry has been introduced.

## Commercial acceptance — candidate
The remote broker rejects non-object JSON, incorrect MIME and numeric PINs, validates ICE batches before changing peer state, bounds rate-limit storage and revalidates guest identity after body reads. HTTP integration tests include malformed objects and atomic ICE rejection. Security documentation now describes the current authentication and transport rather than the obsolete 0.2.0 prototype. The 78-case Chromium suite covers geometry, not all browser behaviors; signing, real devices, security review, network and usability acceptance remain independent gates. No deployment or paid infrastructure was changed.

## Distribution channels
Main CI creates flat Debug artifacts with hashes and a contract report. The publisher verifies the SHA, manifest digest, exact passed inventory and physical-evidence status before creating a beta tagged with the full commit; it does not overwrite existing assets or mark Debug as latest. Signed candidates are manual, main-only and require the protected signing environment, the owner key and NEXUS_SIGNER_SHA256 (the authorized certificate fingerprint). They contain build metadata and hashes and remain private artifacts. Do not configure a new certificate as an upgrade unless it is the authorized signing identity. No existing release, secrets, environment or deployment has been changed. Physical signed-upgrade and other acceptance gates remain pending.

## Receiver experience — resilience
Remote LIVE distinguishes a signaling outage from media failure. Signaling requests back off from one to eight seconds (60 seconds after HTTP 429), without closing a connected stream solely due to a failed poll. A foreground negotiation stuck in new/connecting for at least 35 seconds requests bounded recovery. Exiting LIVE leaves fullscreen and PiP where supported. Internal PCM follows receiver volume, and either ICE candidate being relay is reported as TURN. Tests use a simulated receiver, not a physical network or decoder.

## Low-friction access
LAN and HTTPS access gates now show understandable, status-specific feedback, lock the input and action while a request is active, reset the busy state after completion or lifecycle cancellation, support Enter without submitting IME composition, and expose invalid PIN state to accessibility APIs. The remote reconnect action preserves the muted state rather than treating reconnection as consent to audio. Fresh remote invitations still require a deliberate join action; no bypass of PIN or browser autoplay policies. Tests cover the messages, keyboard and mute continuity; physical usability is not certified.

## Simple recovery at the point of failure
The primary playback panel now presents a short loading, activation or local-error action rather than hiding itself on media errors. The same rate-limited local retry is available from the main player and Compass. A decoder rebuild is only allowed with a fresh matching authoritative source ID and epoch, in the player, with a compatible format and no terminal state. An unsupported container points to the Android receiver or a different source. No retry issues a group command. Presentation updates are deduplicated and screen-reader status is polite. The new tests cover access, terminal state, companion, stale source and incompatible format; real device usability remains to be verified.

## Guest invitation and display continuity
The existing invitation and companion actions use one guest-only builder and sharing path with host authorization, lifecycle guards, duplicate-action prevention, cancellation handling and clipboard/manual fallback. The device panel exposes both invitation types directly, and Zero Config opens the share action for an authorized host. Feedback is available next to the relevant controls. TV selection uses the bounded page request helper and checks the current page, authoritative display, source epoch and generation before issuing a subsequent play request. This prevents a delayed selection response from starting a different source. No owner credentials are shared and no new permissions or services are introduced. The LAN interface removes remaining legacy product branding. Actual sharing support depends on the browser and must be tested on devices.

## Predictable shared playback commands
Current web snapshots carry the source ID, queue epoch and server generation on shared control requests. The server validates all three under the room lock before applying the command; an outdated source returns HTTP 409, partial references return HTTP 400, and existing authentication and permissions still apply. Legacy/native clients without those optional fields retain their existing contract. The browser uses its bounded request helper, ignores responses after page teardown, and rechecks authoritative state rather than automatically retrying uncertain mutations. This addresses delayed commands across source changes, not all simultaneous commands within the same source. Java HTTP and simulated lifecycle regressions were added; full CI is the acceptance gate.

## Stable timeline interaction
Timeline gestures capture the page, decoder, source, queue epoch and room generation at their start. A source change while scrubbing invalidates the gesture; no seek is issued against the new video. Pointer cancellation and release without a changed value clear the gesture, and the auto-hide timer cannot hide controls during active scrubbing. This is a local interaction safeguard in addition to the server's scoped command validation. Existing control permissions remain unchanged.

## Regression coverage review (2026-11-28)
The first timeline regression run failed because the integration fixture attempted to drag before MP4 metadata had loaded, while the new guard correctly rejected disabled input. The fixture now verifies the disabled/loading state, delivers metadata, and retains the original playback-update assertion. Additional tests cover one valid seek, cancellation with a late change, source switching during drag, no chat DOM rebuild for a reaction, duplicate invitation attempts, cancellation, clipboard fallback, stale completion and guest denial. The app also rejects an orphan change event without a valid gesture. All new checks run in the existing player-ui and ecosystem-lifecycle suites. The manifest contains 33 Java and 32 JavaScript entries. Source contracts, JVM HTTP tests, simulated browser behaviors and Chromium layout fixtures do not establish physical TV/Android compatibility, real WebRTC performance, pixel-perfect fidelity, or signing continuity; those remain separate acceptance gates.
