# CINEMA PRO — Estándar de excelencia mundial

**Máxima sofisticación interna. Mínima complejidad para el usuario. Máxima calidad demostrable.**

Objetivo de ingeniería, no certificación ni clasificación comercial frente a terceros.

| Pilar | Evidencia exigida |
| --- | --- |
| Arquitectura | Responsabilidades claras, dependencias justificadas, refactorización incremental con pruebas de comportamiento. |
| Diseño | Identidad Imperial preservada; matriz responsive y comparación humana con referencia aprobada. |
| Experiencia | Cinco participantes nuevos completan crear, invitar, entrar, reproducir, chatear y salir sin asistencia. |
| Rendimiento | Medir arranque, CPU, PSS, batería, FPS, pérdida de cuadros, latencia y sincronización; comparar mismo dispositivo y carga antes/después. |
| Estabilidad | Contratos de recuperación, concurrencia, recursos y sesiones prolongadas de 2/8/24 h; cero cierres o reinicios inesperados en las pruebas. |
| Seguridad | Autorización, límites de recursos, dependencias, historial de secretos, transporte y firma; ninguna excepción sin revisión precisa. |
| Accesibilidad | Teclado, TalkBack, fuente al 200 %, mando TV, foco y legibilidad; revisión física. |
| Compatibilidad | Android, navegador LAN y remoto, Cast y TV; no sustituir hardware por mocks. |
| Código | No añadir complejidad ni deuda sin justificación; mantener una sola fuente de inventario y los umbrales de cobertura. |
| Pruebas | Cada defecto corregido añade o amplía una prueba; preservar las garantías existentes; incluir nuevos contratos en quality/contracts.json. |
| Distribución | APK Release no depurable, firmada por propietario, actualización real con conservación de datos y plan de despliegue. |

## Criterios de decisión

- No añadir funcionalidades innecesarias ni cambiar la estética o retirar prestaciones sin autorización.
- No desactivar pruebas, bajar umbrales ni sustituir evidencia real por afirmaciones.
- No aprobar un commit usando el resultado de otro. Un fallo de infraestructura es diferente de un fallo de código; ambos dejan su comprobación pendiente si no hay evidencia.
- Exigir una reproducción del defecto, corrección mínima y prueba positiva/negativa cuando corresponda.
- Registrar resultados, límites de la prueba, SHA y entorno. Separar análisis estático, pruebas ejecutadas, emulador y dispositivos reales.
- No modificar main, fusionar, publicar ni desplegar sin autorización del propietario.

## Puertas de aceptación

1. Ejecutar el inventario completo con `node quality/verify.cjs --candidate`, cobertura JVM, Lint Debug/Release y la matriz completa de CI.
2. Revisar informes de dependencias, secretos, pruebas de seguridad y firma; resolver los defectos reales, no los avisos por recuentos obsoletos.
3. Ejecutar el [protocolo físico](PHYSICAL_VALIDATION_RUNBOOK.md) con APK exacta y conservar las evidencias. Los objetivos numéricos de aceptación están en `quality/physical-evidence.cjs`; no confundirlos con mediciones obtenidas.
4. Revisar el resultado con una persona independiente y autorizar explícitamente la distribución. Las puertas anteriores no certifican por sí solas un producto TOP GLOBAL.

La complejidad debe resolverla CINEMA PRO, nunca el usuario. El 10/10 no se declara: se demuestra.

## Compatibilidad del entorno de desarrollo

La puerta de calidad ejecuta el mismo inventario en Linux (Node 22) y Windows (Node 26.13.0, Git autocrlf=true y Chromium real). Ambos jobs deben finalizar correctamente; no se omiten contratos para producir un APK. `.gitattributes` fija LF en fuentes y HTML generado, conserva CRLF en lanzadores Windows y excluye binarios. Los contratos de distribución y generación de módulos comprueban explícitamente entradas LF/CRLF, mutaciones efectivas y rechazo de marcadores inválidos. Esto no sustituye la compilación Android local ni la validación física.

Las animaciones deben respetar el [contrato Imperial Motion](IMPERIAL_MOTION.md), mantener acciones sin esperas y conservar el inventario de compatibilidad. Verificar la preferencia de movimiento reducido tanto en Android como en navegadores reales.
