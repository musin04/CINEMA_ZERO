# FlowDev 01 — Análisis de repositorio y requisitos CINEMA PRO

- Base auditada: main, `379f9e8d18fc4264f231b1cc673cb8267b8640b6`.
- Árbol: `da4c520fb3c8173307da7e632089e9d7a2b22629`, 217 entradas, no truncado.
- Tarea: 3dab9887-446c-45f9-950b-6e7f826ccaa3.
- Alcance: inventario completo del árbol, revisión selectiva de configuración, pantallas, pruebas y flujos; no auditoría exhaustiva línea por línea ni ejecución local. Sin cambios de producto.

## Evidencia reproducible

- GitHub: [commit](https://github.com/musin04/CINEMA_ZERO/commit/379f9e8d18fc4264f231b1cc673cb8267b8640b6), [CI](https://github.com/musin04/CINEMA_ZERO/actions/runs/45659731666), job 139366018094; [publicador omitido](https://github.com/musin04/CINEMA_ZERO/actions/runs/45660878942).
- Logs del job: PASS 61 automated contracts; PASS 40 responsive layouts; dos compilaciones principales BUILD SUCCESSFUL. Pasos de verificación ABI/firmas, Release no depurable, Docker y vendor HLS/DASH correctos. Fallo posterior: Failed to CreateArtifact: Artifact storage quota has been hit. Unable to upload any new artifacts. Publicación instalable omitida. No confundir compilación con distribución ni atribuir el fallo a los tests.
- Contraste de quality/contracts.json con árbol Git: 33 Java + 28 JS, cero duplicados, cero archivos declarados ausentes y cero *Test.java/*.test.cjs/*.test.mjs fuera del manifiesto en tests/ y remote/test/. RoomDifferentialProbe.java es un auxiliar, no un *Test.
- Reproducción local desde checkout limpio del SHA (JDK 17, Node 22, Chromium con CHROME_BIN si procede): `node quality/verify.cjs --audit`; `node quality/verify.cjs --candidate`; `node tests/player-responsive.test.cjs`. Con SDK 36, Gradle 8.11.1 y assets vendor preparados como en apk.yml: `gradle --no-daemon -PcinemaAbiSplits=true :app:assembleDebug`; `gradle --no-daemon :app:assembleRelease`. No ejecutados en esta sesión. No reutilizar evidencia de un SHA como resultado de otro.
- Motor FlowDev local, APK descargable del SHA y pruebas físicas: sin evidencia en esta sesión.

## Arquitectura y dependencias

- Android Java 17, AGP 8.10.1, minSdk 26, compile/target 36, 3.2.11/versionCode 45; Media3 1.11.1 (HLS, DASH, Cast y Transformer), WebRTC 150.7871.01, ZXing 3.5.4, AppCompat 1.7.1, Fragment 1.8.9. Gradle 8.11.1 en CI y Codemagic.
- MainActivity (2998 líneas de código incluyendo blancos), NativePlayerActivity, RemoteControlActivity, TvRoomActivity, TabletCompanionActivity, CinemaDialog/CinemaNotice; interfaz programática Android.
- watch.html (~323 KB, 4598 líneas) integra CSS/DOM/controlador de sala LAN; core/ contiene sesión, HTTP/WebSocket, colas, control, recuperación, HLS/DASH y presupuesto de recursos. ShareService/LiveRtcHost/InternalAudioCapture/RemoteLiveBridge gestionan emisión y enlace remoto.
- remote/server.mjs: Node >=22 <27; señalización HTTPS, STUN/TURN, estado en memoria, límites 10 salas/4 pares, TTL sala 3h y par 60s. remote/watch/index.html + viewer.js son una superficie visual distinta. Docker/Caddy/coturn opcionales. No se inspeccionó infraestructura desplegada ni se modificaron secretos.
- CI usa quality/verify.cjs y quality/contracts.json como inventario común; Codemagic manual usa el mismo gate y empaqueta ARM64 Debug. Release de firma del propietario es separado. No hay Gradle Wrapper en árbol: dependencia de provisión de Gradle en cada entorno.

## Hallazgos y prioridades (confirmación estática vs riesgo)

| ID | Prioridad | Evidencia | Acción/aceptación |
| --- | --- | --- | --- |
| F01 | P0 distribución | CI logs: cuota de artefactos agotada después de compilación | Resolver almacenamiento con el propietario; preservar todos los gates; diferenciar build de disponibilidad APK; no publicar sin permiso. |
| F02 | P0 cobertura | tests/player-responsive.test.cjs:13 elimina scripts; 19,25,85 fija anchos y alturas; oculta socialSection/queueSection/roomPeople antes de medir | Añadir prueba de navegador con scripts reales, chat/cola/personas, foco y teclado, 568x320 y 640x360 landscape, resize y safe area. Mantener 40 casos actuales. |
| F03 | P0 chat | F02 y tests/player-ui.test.cjs validan contratos/estado simulado, no interacción y geometría simultánea del chat en fullscreen | Reproducir vídeo real/local; abrir chat lateral compacto, escribir, enviar, desplazarse, pausar, reanudar y cerrar sin perder emisión/posición; probar permiso invitado y rotación. Riesgo, no fallo visual confirmado. |
| F04 | P1 Android | TabletCompanionActivity.java:67-105 formulario vertical sin ScrollView en ese tramo, manifest adjustResize; TvRoomActivity.java:118-123 y 230-238 selección inicial de anchura, menú 365dp y etapa compacta 265dp | Probar ventana corta, multiventana, fuentes 1.3x/2x e IME. Si se confirma recorte, usar viewport disponible/scroll, no fijar tamaños por dispositivo. |
| F05 | P1 accesibilidad | NativePlayerActivity.java:303,309 asigna salida 85x38dp y bloqueo 47x43dp | Objetivo táctil de 48x48dp o delegación equivalente verificada, sin solapamiento; TalkBack, foco D-pad, contraste y reducción de movimiento. |
| F06 | P1 cobertura remota | remote/test/viewer.test.mjs usa entorno simulado; player-responsive solo carga watch.html LAN | Probar remote/watch/index.html en Chromium real, estados PIN, LIVE vertical/horizontal, reconexión, PiP/fallback y opciones; verificar Firefox/Safari reales por separado. |
| F07 | P1 mantenibilidad | MainActivity.java y watch.html concentran responsabilidades; CSS tiene varias generaciones y reglas !important | Inventariar tokens, componentes, especificidad y estados; cambios pequeños con snapshots antes/después; no reescritura global. |
| F08 | P1 paridad de pruebas | remote/package.json test solo llama integration.test.mjs; gate central incluye además cloudflare, viewer y viewer-resilience | Documentar gate canónico y alinear comando remoto en una fase posterior sin retirar pruebas. |
| F09 | P1 seguridad/recuperación | AndroidManifest.xml:20 permite cleartext global; LAN HTTP documentado; remote/server.mjs:19-20 estado en memoria | Revisar alcance del tráfico claro, protección tokens/CSRF, expiración, reinicio del broker y redes NAT/TURN; conservar LAN/Cast; no afirmar vulnerabilidad explotable sin prueba. |
| F10 | P1 evidencia física | quality/contracts.json enumera 7 evidencias físicas y verify.cjs las deja not_verified | Ejecutar matriz móvil/tablet/TV/Cast, reproducción 2h, redes, batería/CPU/memoria, usabilidad y actualización firmada antes de release. |

## Requisitos de fase 2

Conservar estética cinematográfica y navegación actual, controles 5/10/30, sala privada PIN/QR, chat/reacciones/cola, controles de propietario, reproducción local/remota, LIVE, recuperación, audio/subtítulos, PiP y Cast. Prohibido ocultar controles necesarios solo para pasar pruebas.

Matriz: cada superficie (inicio, biblioteca, creación/gestión sala, invitación, ajustes/diagnóstico, reproductor nativo y web LAN, LIVE local/remoto, chat, cola, personas, mando, companion y TV); web anchos 280/320/360/393/430/620/768/844/1024/1440 CSS px, alturas cortas 320/360/420, tablet y escritorio; Android API 26/30/33/34/35/36, orientación, tamaño de fuente, teclado y recortes; TV D-pad. Estados vacío/cargando/error/desconexión/reconexión/permiso denegado/activo, textos largos y listas extensas.

Criterios: sin overflow horizontal involuntario, recortes ni superposición de acciones; controles esenciales alcanzables, foco visible, texto legible y contraste WCAG AA como objetivo de comprobación; vídeo conserva proporción salvo modo llenar explícito; al abrir/cerrar chat no cambia reproducción ni se pierde mensaje; preservar estado durante pausa/rotación/reconexión, respetar permisos. Medir rendimiento comparando mismo dispositivo/red/contenido, investigar regresión >10% conforme a docs/PRODUCTION_READINESS.md. No garantizar ausencia absoluta de fallos.

## Backlog funcional posterior a estabilidad

- P1 chat lateral no modal estilo directo, modo compacto y control de reproducción simultáneo.
- P1 diagnóstico de calidad basado en datos reales (latencia, fotogramas, bitrate, reconexión, tipo de conexión).
- P2 perfiles de calidad adaptativos con elección automática/manual y límites de datos.
- P2 centro de sesión multidispositivo (quién controla, destino actual, transferencia de pantalla sin perder posición, con autorización).
- P2 reanudación contextual, accesos rápidos y modo sencillo; no duplicar capacidades existentes.
- P3 marcadores privados y reacciones sincronizadas, con límites y privacidad. Validar necesidad y compatibilidad antes de implementar.

## Cierre

Entregable documental; no cambia código, dependencias, pruebas ni versiones. No se ha ejecutado gate en el nuevo commit documental. CI ignora cambios exclusivamente Markdown; no crear una ejecución artificial ni borrar artefactos para aparentar éxito. La fase solo puede cerrarse para FlowDev cuando la integración autorizada sea visible en main y el motor local registre el SHA. Siguiente tarea propuesta: definir arquitectura y criterios de aceptación (1c1c5d6e-d842-4b23-9f8a-8bfb393b0608). No desplegar ni cambiar credenciales.
