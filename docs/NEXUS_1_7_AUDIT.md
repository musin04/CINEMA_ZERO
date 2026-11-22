# CINEMA ZERO NEXUS 1.7 — Auditoría técnica y resolución

Fecha: 22/11/2026. Alcance: aplicación Android, servidor HTTPS para LIVE SHARE remoto, visor WebRTC y pruebas automatizadas.

## Auditoría de fallos

| Riesgo | Diagnóstico 1.6 | Resolución 1.7 | Verificación |
| --- | --- | --- | --- |
| **Crítico: ICE atascado** | La cola de hasta 128 candidatos se enviaba entera al servidor que admite máximo 32; HTTP 413 permanente y fallo de conexión | Lotes de 32, conservar pendientes en error, confirmar solo con HTTP 2xx | Compilación Android + pruebas de señalización |
| **Alto: pérdida ICE web** | ICE saliente descartado tras fallo temporal de POST | Cola local limitada a 128, reintento en el sondeo y limpieza al salir | Simulación VM del visor, POST falla primero y luego funciona |
| **Medio: solapamiento sondeos web** | El setInterval podía iniciar sondeos simultáneos y competir por datos | Exclusión con pollBusy y timeout de 8,5 s | Simulación VM + sintaxis JS |
| **Medio: diagnósticos sin evidencia** | La web decía WebRTC conectado pero no si usaba relay | Distinguir candidato ICE relay mediante getStats, con alternativa si stats no disponible | Test de getStats con candidato relay |
| **Alto: NAT simétrico / redes restrictivas** | STUN público, ningún relay configurado en Railway | Integración servidor de credenciales efímeras Cloudflare TURN, además de coturn VPS opcional | Contratos con API Cloudflare simulada; falta cuenta real/relay físico |
| **Alto: claves permanentes TURN** | Solo coturn HMAC; Cloudflare no interoperable | Clave del proveedor solo en variables Railway; API emite credenciales cliente de 4 h; URL permitidas restringidas | Test Cloudflare con clave privada falsa y lista maliciosa |
| **Medio: abuso de PIN por cabeceras IP** | El servicio confiaba en X-Forwarded-For sin separar modo proxy y socket | Modo seguro por defecto basado en socket, opción X-Real-IP solamente con proxy de confianza | Regresión con cabeceras XFF falsificadas |
| **Alto: anfitrión no puede reconectar** | Tras 45 s sin HTTP, incluso el anfitrión autenticado recibía 503 en cada intento de recuperar su sala | Permitir reanudación del propietario autenticado antes de que la sala expire; bloquear a invitados mientras el host no se valide | Prueba con reloj avanzado 46 s y token incorrecto/correcto |
| **Medio: coste por credenciales no revocadas** | Un invitado podía seguir utilizando credenciales TURN vigentes después de salir | Revocación Cloudflare best-effort al salir, cerrar sala o expirar la sesión; TTL 4h como tope si falla el proveedor | Test de revocación con API simulada |
| **Alto: provider TURN falla** | Sin interfaz para detectar fallo de expedición | HTTP 503 y no reservar plaza de espectador si TURN configurado no puede emitir credencial | Test de indisponibilidad del proveedor |
| **Medio: compilación y regresiones** | Versión Android 1.6.0 | versionCode 17, 1.7.0, pruebas y artefactos separados por CI | GitHub Actions verde necesario antes del merge |

## Arquitectura con infraestructura disponible

Señalización HTTPS: Railway, proyecto independiente cinema-zero-remote, función cinema-zero-https, URL https://cinema-zero-https-production.up.railway.app.

ICE actual: STUN público. El servidor indica turnConfigured: false. **No se ha desplegado TURN ni autorizado facturación para Cloudflare.** Un estado HTTP SUCCESS, una pantalla que diga CONNECTED o una compilación verde no prueban reproducción entre redes ni conectividad relay.

Cloudflare TURN (opcional) requiere TURN Key ID y su token de API privados, configurados exclusivamente en Railway. La API oficial usa POST /v1/turn/keys/{key_id}/credentials/generate-ice-servers con TTL 14400. El servicio filtra endpoints a los permitidos por Cloudflare, excluye puerto 53 e incluye TLS sobre TCP/443.

Cloudflare publica una franquicia de 1.000 GB de egreso Realtime compartida, y 0,05 USD/GB después; las condiciones se deben comprobar antes de activarlo. Sin un control garantizado de límites, hay riesgo económico. Manual: https://developers.cloudflare.com/realtime/turn/generate-credentials/ y https://developers.cloudflare.com/realtime/turn/faq/

## Pendientes que no se pueden afirmar como resueltos

1. **TURN operativo de verdad:** no existe aún una credencial Cloudflare TURN conectada al proyecto ni un coturn público certificado. Requiere proveedor y decisión de consumo.
2. **Prueba Android + navegador en redes físicas distintas**, incluida Wi-Fi doméstica, CGNAT móvil y política relay. No es realizable únicamente con mocks o CI sin dispositivos.
3. **Conexiones muy restringidas:** un firewall puede bloquear TURN/TLS/443 y ciertos navegadores pueden impedir la captura de contenido protegido. Ninguna implementación puede garantizar compatibilidad universal.
4. **Persistencia de salas:** Railway aloja una instancia en memoria; reinicios, sueño de contenedor o despliegues invalidan salas. Redis/almacenamiento compartido requiere infraestructura y diseño adicional.
5. **Aplicación de producción:** APK de CI es debug; firma Android estable y actualización in-place han de probarse con una clave de publicación protegida.
6. **Costes:** Railway y un eventual proveedor TURN consumen cuotas; el código por sí solo no garantiza cero gastos.
7. **Audio interno:** se emite como PCM experimental por DataChannel cuando Android lo permite; no se garantiza sincronía perfecta ni captura de aplicaciones protegidas.

## Veredicto de auditoría

La versión 1.7 reduce fallos reproducibles en señalización y prepara una solución real para NAT restrictivos mediante TURN gestionado sin incrustar secretos en clientes. El siguiente criterio de salida no es solo CI verde: habilitar TURN autorizado, obligar ICE relay en dos redes reales, visualizar al menos varios minutos de vídeo/audio y verificar recuperaciones, gastos y permisos Android.
