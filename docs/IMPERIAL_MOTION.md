# Imperial Motion — CINEMA PRO

El movimiento es una capa visual, nunca una condición para ejecutar una acción. Esta iteración conserva la identidad Imperial, las rutas, los tamaños y los permisos existentes.

| Interacción | Duración nominal | Implementación |
|---|---:|---|
| Pulsar y soltar | 85 / 145 ms | Escala mínima 0,985 y ripple existente |
| Revelar una pantalla, panel o controles | 190 ms | Opacidad, sin desplazamiento del layout |
| Ventana modal | 200 / 120 ms | Escala mínima y alpha, animación de ventana Android |
| Hoja inferior | 220 / 140 ms | Desplazamiento corto (6% / 4%) y alpha |
| Foco D-pad TV | 130 ms | Escala máxima 1,025; indicador de foco intacto |
| Señal de carga web | 2 × 540 ms | Pulso de opacidad finito, mensaje real intacto |

Los paneles nativos se ocultan sin retardo. En web, el cierre y desmontaje del chat y los menús son inmediatos deliberadamente para que no quede una superficie invisible bloqueando el vídeo ni el teclado; el retorno del botón tiene su microtransición. No se animan el vídeo, el tamaño del reproductor, el scroll, la línea temporal, ni cada actualización de red. No hay nuevas dependencias, animaciones infinitas, capas de hardware persistentes ni bucles JavaScript de decoración.

Android utiliza `ValueAnimator.areAnimatorsEnabled()` para las transiciones nuevas y respeta el escalado del sistema para los animadores de estado y ventanas. Los navegadores solo incorporan las reglas nuevas dentro de `prefers-reduced-motion: no-preference`. El modo TV del navegador no recibe estas animaciones; Android TV conserva su foco visual sin escala animada cuando los animadores están deshabilitados.

## Verificación

- Contrato `tests/imperial-motion-contract.test.cjs` en el inventario compartido, sin quitar pruebas existentes.
- Pruebas LAN y remotas reales con Chromium/CDP, Firefox y WebKit, incluyendo cambios de preferencia del sistema; geometría responsive existente intacta.
- Instrumentación Android con vistas reales: pulsación inmediata, ciclos rápidos de visibilidad y conservación de animadores existentes.
- Revisión manual en móvil, tablet y TV: abrir/cerrar repetidamente, rotación, chat horizontal, teclado, bloqueo, controles en vídeo, TalkBack y animaciones deshabilitadas.
- La fluidez, latencia, batería y memoria deben medirse en dispositivos físicos con el APK exacto. No se declara un valor de FPS ni una mejora de batería sin esas mediciones.

No hay cambio de versión comercial ni publicación automática de APK en esta rama experimental.
