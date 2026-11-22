# CINEMA ZERO NEXUS 2.0 — Sistema visual grafito

Fecha: 22/11/2026. Base: 1.9.1. Objetivo: interfaz profesional, legible, coherente, limpia y con menos distracciones. **Este release no sustituye ni reimplementa el motor WebRTC o el backend.**

## Principios

- Una sola paleta neutral: fondo `#0C1117`, superficies `#171F29`, elevación `#202A35`, líneas `#303C49`, texto `#EEF3F7`, texto secundario `#A5B5C3`, acento `#D8E3EB`.
- Reservar verde y rojo exclusivamente para estados semánticos de éxito y error. Eliminar degradados multicolor, brillos intensos, sombras decorativas y animaciones que distraen.
- Distinción inequívoca entre acción principal (botón claro), acción secundaria (botón oscuro con borde) y opciones avanzadas (panel plegado).
- Cinco destinos Android persistentes: Inicio, Contenido, Sala, LIVE, Opciones; las pestañas conservan las instancias de los formularios. En la sala web: Reproductor, LIVE, Lista, Invitados, Opciones.
- En Inicio, estado real y acciones de acceso rápido por delante del texto introductorio. Barra superior compacta, menú accesible y pie de navegación fijo.
- Recortar título/barra superior en teléfonos estrechos sin ocultar el estado general del panel Inicio. Elementos de acción con objetivos táctiles alrededor de 48–52 dp o superiores.
- No alterar las restricciones de permisos, PIN, reproductor oficial de YouTube, capturas protegidas, retransmisión, TURN o consentimiento de Android.

## Áreas modificadas

| Superficie | Cambios |
|---|---|
| Android principal | Valores semánticos centralizados, fondo uniforme, cabecera compacta, resumen operativo primero, tarjetas neutrales, botones con feedback Ripple, barra inferior legible y tema de plataforma oscuro |
| Sala web LAN | Tokens CSS neutralizados, navegación y tarjetas discretas, controles jerarquizados, pantalla de acceso PIN, cola, diagnósticos, modo cine y adaptación móvil |
| Visor remoto HTTPS | CSS reorganizado, pantalla de vídeo protagonista, conexión PIN compacta, controles principales visibles, menú avanzado plegado, orientación y móvil |
| Media3 | Controles, tipografía, subtítulos, línea de tiempo y fondos adaptados a paleta neutra |
| Android TV | Enfoque de mando con contraste, panel lateral, campos y barra de vídeo neutros |
| Marca | Icono vectorial y banner de Android TV en la misma paleta |
| Calidad | Pruebas de preservación de funciones/IDs, versión, sistema de color y disposición de Inicio |

## Compatibilidad y comprobaciones

- `node tests/navigation-ui.test.cjs`: estructura Android y HTML, pestañas persistentes, IDs antiguos, superposición del PIN, opciones plegadas, colores y versión.
- `node tests/player-ui.test.cjs`, `node remote/test/viewer.test.mjs` y restantes pruebas del CI comprueban lógica existente; los cambios web de esta versión son de presentación y no renombran sus IDs.
- Las compilaciones `assembleDebug` y `assembleRelease` validan recursos XML y Java. Un build verde **no verifica píxel a píxel** ni accesibilidad con TalkBack.
- Pruebas físicas todavía recomendables: móvil de 320–380 dp, Android 14/15/16, pantalla horizontal y PiP, tablet, Android TV con mando, Chrome Android y Safari iOS. Verificar que el teclado no cubre los formularios, contraste bajo brillo solar, fuentes ampliadas, gestos y continuidad de medios al cambiar de pestaña.
- El visor HTTPS versionado en `remote/watch/index.html` **no se actualiza en el servicio Railway activo** al fusionar el repo mientras éste utilice fuente embebida. Se mantiene el seguimiento independiente en el issue #21. No modificar servidores ni credenciales por un cambio meramente visual.
- Las APK de debug pueden estar firmadas con certificados distintos entre runs y no instalarse como actualización directa.

## Veredicto de entrega

Diseño de la versión 2.0.0 integral al nivel del código y con cobertura automatizada de contratos; la calidad visual final sobre dispositivos reales debe evaluarse por separado. No se declara «perfección universal» sin pruebas físicas en múltiples tamaños de pantalla.
