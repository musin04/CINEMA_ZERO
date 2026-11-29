# Cinema Pro — mantenimiento técnico

## Fuentes de interfaz

- Android: `MainActivity` coordina navegación y servicios; `CinemaUiFactory` dibuja controles, `CinemaMediaInspector` analiza archivos, `InviteSeal` representa estado, `CinemaQrController` controla un trabajo QR activo y uno pendiente, `CinemaLanScanner` busca red en segundo plano y `core/MediaShareLink` analiza enlaces compartidos sin depender de Android.
- Web LAN: editar `web/room/watch.template.html`, `web/room/css/` y `web/room/js/`. Las políticas puras viven en `policy.cjs`, `adaptive-policy.cjs`, `compass-policy.cjs` y `presentation-policy.cjs`. Los 12 fragmentos JS mantienen orden de evaluación; están separados por arranque, recuperación, chat, cola, diagnóstico, LIVE, estado, decodificadores, sincronización, entrada y cine. Ejecutar `node quality/watch-modules.cjs --write`; el único HTML autocontenido se conserva para el servidor LAN.
- No añadir overrides CSS sin comprobar las reglas actuales; el contrato impone un presupuesto máximo de !important. Reducir la cascada por cambios pequeños con revisión real de geometría, no mediante eliminación indiscriminada.
- El broker remoto sigue siendo una instancia con estado efímero. Mantener el límite de salas y la autenticación; nunca exponer credenciales ni confiar en X-Real-IP sin un proxy que sobrescriba la cabecera y bloquee acceso directo.

## Verificación

```bash
node quality/watch-modules.cjs
node quality/verify.cjs --candidate
./gradlew :quality-jvm:check
./gradlew :app:lintDebug :app:lintRelease
```

JaCoCo instrumenta cada contrato JVM del inventario en un proceso separado. Los umbrales existentes se mantienen en políticas seleccionadas y se genera cobertura del núcleo completo; no confundir cobertura medida con el objetivo. La mutación es dirigida, no una puntuación exhaustiva PIT.

La matriz LAN utiliza el HTML real con PIN, chat y controles de teclado. Los tests instrumentados cubren el ciclo de vida Android. TalkBack, mando físico y escala de fuente al 200% necesitan evidencia real. La verificación de certificados unitarios no sustituye la instalación de una APK realmente firmada.

## Rendimiento y privacidad

Se limita el trabajo QR y de detección LAN, se descartan resultados obsoletos y se evita descifrar credenciales de salas inactivas durante cada tick de UI. El receptor remoto exporta solo métricas agregadas y no datos de invitaciones. No se han medido todavía memoria, consumo, tiempo de arranque o tamaño final de esta candidata.

Los resultados de CI, las cuotas del proveedor, la firma propietaria y las pruebas físicas son controles independientes. No cambiar estados de aprobación sin evidencia. Ver [guía física](PHYSICAL_VALIDATION_RUNBOOK.md), [firma](STABLE_UPDATES.md), [privacidad](PRIVACY.md) y [auditoría](AUDIT_REMEDIATION_20261128.md).

## Estándar de excelencia

Aplicar [los criterios de calidad](QUALITY_STANDARD.md) a cada cambio. El verificador rechaza reducciones del inventario mínimo y descubre contratos ejecutables no registrados. Una prueba nueva debe incorporarse al inventario canónico en el mismo cambio. Los datos de CI no sustituyen la aceptación física.

### Almacenamiento multimedia

Las importaciones y conversiones nuevas usan nombres temporales separados, publican mediante renombrado y comparten reservas de bytes aún no escritos. Se conserva la reserva mínima de 64 MB y los límites individuales anteriores. Los archivos completos consumen espacio real y no se eliminan por antigüedad: podrían pertenecer a la cola, a un borrador o a un reproductor. Las copias temporales propias inactivas de más de 24 horas se limpian al preparar una importación; no se elimina retrospectivamente ningún archivo con el prefijo de un vídeo publicado. La gestión de una cuota total de vídeos completos requiere un inventario de referencias y una política de retención explícita.
