# Política de seguridad — Cinema Pro Imperial (candidata 3.2.11)

## Uso previsto y límites
- Las salas LAN están destinadas a redes de confianza (WPA2/WPA3 o hotspot). HTTP local no cifra vídeo ni mensajes; el PIN no protege contra un atacante capaz de interceptar tráfico. No publiques el puerto 8765 ni abras túneles al servidor local.
- Las salas usan identificadores aleatorios, PIN de seis cifras, credenciales de sesión y credencial separada del anfitrión. El anfitrión controla permisos compartidos y puede revocar invitados. No compartas la URL del propietario, PIN ni cookies fuera del grupo de confianza.
- Las órdenes mutables requieren autenticación, origen permitido y cabeceras de control. Hay límites de solicitudes, tamaños y participantes. No constituyen una certificación ni protección absoluta frente a ataques distribuidos.
- Android solicita consentimiento del sistema para MediaProjection; el audio interno depende del permiso de captura de la aplicación de origen. No se elude DRM ni FLAG_SECURE. La vista complementaria no requiere cámara ni micrófono.
- Android Auto Backup está desactivado; la configuración de extracción excluye session.xml. La recuperación de sesión usa datos locales. El receptor remoto utiliza sessionStorage para recuperar la sesión en esa pestaña; al salir explícitamente se borran sus credenciales.

## LIVE remoto
- Señalización HTTPS autenticada, WebRTC con DTLS/SRTP y TURN opcional. El servidor de señalización no recibe el vídeo. TURN no garantiza conectividad ni constituye una auditoría de cifrado extremo a extremo.
- Salas efímeras en una sola instancia de servidor; el reinicio del proceso elimina sesiones. Se aplican límites a PIN, tamaño de solicitudes, SDP/ICE y tabla de intentos. El proveedor TURN requiere configuración privada y verificación real.
- No introduzcas URLs de contenido con secretos. Proveedores externos (incluidos YouTube y servidores de vídeo) pueden recibir datos de conexión según su propio servicio.

## YouTube
El modo YouTube utiliza el reproductor oficial IFrame: no descarga ni proxifica YouTube, no evita publicidad ni restricciones del contenido y requiere Internet. Se valida el identificador de vídeo; CSP y política de referer específicas permiten el reproductor oficial. La compatibilidad real con navegadores y políticas de YouTube necesita validación.

## Verificación y comunicación de vulnerabilidades
Los contratos de autorización, revocación, Range, origen, estado, recuperación y compilación se ejecutan en CI. Las pruebas físicas, auditoría independiente y exposición pública no están certificadas. Consulta docs/PRODUCTION_READINESS.md y remote/README.md.

Comunica vulnerabilidades al mantenedor mediante un canal privado. Incluye versión, SHA, pasos de reproducción y evidencia redactada, nunca secretos de inscripción, cookies, PIN ni contenido privado. No se declara un plazo de respuesta ni una política de recompensas.


## Candidate review and operational metrics

Use isolated test rooms and synthetic media. Do not probe a deployed service without the operator's authorization. Verify authentication, IPv4/IPv6 normalization, distributed PIN budgets, proxy trust, rate-table pressure, session recovery, credential storage, APK updates and revocation. Record exact commit, commands, environment and evidence separately from source review.

The broker currently uses one instance with in-memory rooms. Horizontal replicas require a reviewed shared-state design; a restart invalidates remote rooms. The authenticated `/api/admin/metrics` endpoint exposes aggregate operational measurements only. Poll at most once per minute; alert on capacity, PIN lock and event-loop delay. Keep the enrollment credential private and do not send it to external monitoring systems.

A qualified independent review and deployment verification are release gates. Automated checks and this document are not an external penetration test.
