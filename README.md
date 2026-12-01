# CINEMA PRO — Android, TV y salas privadas

Candidata Imperial 3.2.13 (versionCode 47). Comparte un vídeo o una emisión LIVE con una sala privada, desde Android, navegadores, Android TV y Google Cast compatible. No se afirma que la candidata esté certificada para producción.

## Empezar
- [Ver juntos: guía de una página](docs/QUICK_START.md)
- [Arquitectura de salas y ecosistema](docs/CINEMA_ECOSYSTEM.md)
- [Privacidad y permisos](docs/PRIVACY.md)
- [Preparación comercial y evidencias](docs/PRODUCTION_READINESS.md)
- [Pruebas físicas y recogida de métricas](docs/PHYSICAL_VALIDATION_RUNBOOK.md)
- [Mantenimiento técnico](docs/MAINTENANCE.md)
- [Estándar de excelencia y criterios de aceptación](docs/QUALITY_STANDARD.md)
- [Remediación de auditoría](docs/AUDIT_REMEDIATION_20261128.md)
- [Actualizaciones y firma](docs/STABLE_UPDATES.md)
- [Cinema Cloud Zero, costes, persistencia y migración](remote/README.md)
- [Historial íntegro de versiones](docs/RELEASE_HISTORY.md)

## Desarrollo y comprobaciones

Usa Java 17, Node 22, Android SDK 36 y el Gradle Wrapper incluido.

```bash
node quality/verify-gradle-wrapper.cjs
node quality/watch-modules.cjs
node quality/verify.cjs --candidate
./gradlew :quality-jvm:check
./gradlew :app:lintDebug :app:lintRelease
```

Para editar el reproductor, modifica la plantilla y las fuentes ordenadas en `web/room/`. Ejecuta `node quality/watch-modules.cjs --write` y revisa el resultado. Android entrega un HTML autocontenido, no depende de un servidor de recursos.

El APK instalable de distribución debe firmarse con el certificado estable autorizado del propietario. Las publicaciones automáticas Debug quedan desactivadas en esta candidata. El CI de Android, cobertura, matriz de navegadores y emulador no certifica dispositivos físicos.

La sala LAN usa HTTP local: utiliza una red de confianza. El acceso remoto necesita señalización HTTPS y TURN cuando corresponda.

## Estado de publicación

No fusionar, habilitar el canal estable ni desplegar el broker hasta validar la candidata, la firma y las evidencias físicas. Las credenciales y certificados privados nunca se incluyen en el repositorio.

### Canal beta privado (ARM64)

[Configuración única por el propietario y descarga directa](docs/PRIVATE_BETA.md). La plantilla no publica APK en este repositorio público ni usa las claves oficiales.

La CI ejecuta el inventario completo de contratos también en Windows con Node 26.13.0 y Chromium. Git conserva finales de línea canónicos para evitar diferencias de generación entre plataformas.

Consulta [Imperial Motion](docs/IMPERIAL_MOTION.md) para los tokens de animación, accesibilidad y pruebas de regresión.
