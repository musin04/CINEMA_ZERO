# CINEMA ZERO 1.7 · HTTPS remoto y TURN opcional

**Estado verificado:** señalización HTTPS desplegada en https://cinema-zero-https-production.up.railway.app. Todavía no hay TURN configurado en Railway. El servicio HTTPS no transmite vídeo por sí mismo; MediaProjection, ICE y la conexión WebRTC real se deben probar entre dos teléfonos. CASA360 permanece separado.

## Arquitectura

- Anfitrión Android (ShareService + LiveRtcHost): MediaProjection y permiso Android del usuario; se registra con una clave privada de matrícula `CZ_ENROLLMENT_KEY` de al menos 32 caracteres en el backend HTTPS.
- Señalización de una sola instancia Node 22: memoria con salas efímeras (máximo 10 salas, 4 invitados por sala, hasta tres horas), PIN 6 cifras + identificador de sala 160 bits, tokens de portador aleatorios de 256 bits, límites de longitud y tasa de solicitudes.
- En despliegues VPS, Caddy obtiene certificado TLS de ACME y expone HTTPS/443 y redirige desde HTTP/80.
- coturn opcional con autenticación REST HMAC-SHA1 y credenciales de cuatro horas. `TURN_AUTH_SECRET` permanece **solo** en el servidor (nunca APK o web).
- Invitados: navegador HTTPS en `/watch/ID#pin=######` con WebRTC directo o TURN (según ICE). Vídeo/sonido van por SRTP/DTLS entre anfitrión y espectador; el servidor HTTPS retransmite solo SDP/ICE, no imágenes ni PCM.
- El anfitrión solo efectúa conexiones HTTPS salientes, sin abrir puertos ni configurar NAT en el móvil.
- YouTube y ficheros compartidos por HTTP LAN no se convierten en retransmisión remota automáticamente: esta función es **LIVE SHARE**.

## Resolver redes que bloquean conexiones directas: TURN gestionado o VPS

Railway ofrece HTTPS para la señalización pero no los puertos UDP públicos requeridos por un relay coturn completo. La propiedad turnConfigured de /health informa si existe configuración, no demuestra un enlace de vídeo.

### Alternativa A: Cloudflare Realtime TURN

En el servicio de Railway cinema-zero-https, añadir como variables privadas CF_TURN_KEY_ID y CF_TURN_API_TOKEN, creadas en Cloudflare Realtime TURN. En ese servicio Railway se recomienda TRUST_PROXY_CLIENT_IP=1: confiar en X-Real-IP solo si Railway sobreescribe la cabecera, sin permitir conexiones directas al puerto.

El broker solicita credenciales efímeras por anfitrión y espectador, de cuatro horas (14400 segundos), limita los endpoints aceptados y permite TURN por UDP, TCP y TLS/443. Los secretos permanentes nunca se envían a la APK ni al navegador. Si Cloudflare falla, la conexión no se anuncia como TURN activa. No mezclar estas variables con TURN_AUTH_SECRET y TURN_URLS de coturn.

Costes: Cloudflare documenta una franquicia de 1.000 GB de salida compartida de Realtime, seguida de 0,05 USD por GB. No existe en esta app un límite automático garantizado que impida cargos. Comprueba alertas y condiciones del proveedor: https://developers.cloudflare.com/realtime/turn/faq/

La integración está IMPLEMENTADA pero NO ACTIVADA en Railway hasta proporcionar las dos credenciales desde el panel privado. No compartas tokens en chats, código ni capturas.

### Alternativa B: VPS propio y coturn

El despliegue Docker Compose incluido requiere Linux, IP pública y puertos UDP de relay abiertos. El VPS puede tener coste. Las opciones A y B son excluyentes.

**Validación definitiva:** conectar Android anfitrión y navegador invitado en dos redes independientes, confirmar que el candidato seleccionado es de tipo relay y que se reciben imagen y audio. La conexión puede fallar incluso con TURN en redes extremadamente bloqueadas.

## Requisitos para despliegue VPS propio

Un **servidor Linux con IPv4 pública**, Docker Engine + Docker Compose, dominio con dos registros A apuntando al servidor, acceso TCP 80/443/3478 y UDP 3478 y UDP 49160-49200. El alojamiento podría tener costes y límites de tráfico: verifícalos antes de contratar. No requiere cuenta Vercel ni afectar a la base de datos CASA360; Vercel Functions no es una instancia adecuada para ejecutar coturn como relay UDP.

## Instalación en tu propio VPS (sin publicar credenciales)

```bash
cd remote
cp .env.example .env
openssl rand -hex 32
openssl rand -hex 32
```

Utiliza **dos valores distintos** generados arriba: uno para `CZ_ENROLLMENT_KEY`, otro para `TURN_AUTH_SECRET`. Edita `.env` y sustituye `CINEMA_DOMAIN`, `PUBLIC_ORIGIN`, `TURN_DOMAIN`, `TURN_PUBLIC_IP`, `TURN_REALM`, `TURN_URLS` y las claves. Nunca subas `.env`, tokens, certificados ni URL privadas de salas a GitHub o capturas públicas. Si el proveedor te asigna NAT, configura `TURN_PUBLIC_IP` y puertos externos en consecuencia; un VPS con IPv4 pública directa es más sencillo.

```bash
chmod 600 .env
docker compose config -q
docker compose up -d
docker compose ps
curl --fail-with-body https://TU_DOMINIO/health
```

El JSON de `/health` indica si la configuración TURN está presente, **no prueba que la red UDP sea accesible**. Comprueba también el certificado HTTPS, el firewall del proveedor y `docker compose logs coturn`. Para validar un relay real usa una prueba ICE con `iceTransportPolicy: "relay"` en dispositivos separados. La verificación definitiva debe demostrar un candidato `relay` seleccionado y recepción de vídeo/audio.

## En el anfitrión Android

1. Instala una APK firmada con continuidad de certificado respecto a la anterior; no desinstales sin guardar tus ajustes.
2. Crea una sala normal y pulsa **Compartir mi pantalla · LIVE**. Android vuelve a pedir consentimiento para cada sesión.
3. Ve a **Live Share entre redes · HTTPS**. Introduce el dominio HTTPS real y la clave privada de inscripción del servidor (no un PIN). Pulsa **Habilitar acceso remoto LIVE**.
4. Copia el nuevo enlace HTTPS con PIN y compártelo privadamente. El espectador abre la URL desde datos móviles u otra Wi-Fi e inicia la recepción con un toque.
5. Al acabar, detén el acceso remoto y LIVE SHARE. Detener la sala también corta la proyección.

## Seguridad y limitaciones

- El navegador remoto recibe un token de espectador solo tras introducir el PIN; el PIN llega por POST HTTPS. El PIN y el token efímero de espectador se conservan en `sessionStorage` de esa pestaña para recuperar una sesión tras recarga; se borran al salir explícitamente o si la sala deja de existir. No se guardan en `localStorage`.
- La clave privada de matrícula se introduce manualmente en la app y se borra del campo tras enviarse. **No es una clave de acceso público**: solo la conoce el titular del servidor.
- Una misma IP tiene límites de creación/intentos de PIN; el servidor también limita salas y espectadores. No sustituye un WAF, ni detección de ataques distribuidos.
- Una sola instancia Node mantiene la información en memoria: un reinicio elimina todas las salas y credenciales. No escalar horizontalmente sin almacenamiento compartido y coordinación.
- La conexión WebRTC no es perfecta: en redes corporativas puede requerirse TURN/TLS por 443, que **no está configurado** en este compose (coturn ofrece UDP/TCP en 3478). Este despliegue no es un servicio TURN/TLS 443 universal.
- El proveedor coturn puede generar tráfico de salida facturable. Monitoriza consumo y límites; el código no instala límites de gasto externos.
- El servidor no graba el vídeo. Los espectadores reciben lo que Android permite mostrar/capturar, nunca DRM o `FLAG_SECURE`.
- No afirmes que una conexión interred funciona porque el backend responde a `/health`. Hay que demostrar ICE y vídeo entre **dos redes reales**.

## Pruebas automatizadas

`node remote/test/integration.test.mjs` y `node remote/test/cloudflare.test.mjs` validan la máquina de estados en memoria, autorización, PIN, máximo de espectadores, SDP/ICE, respuesta, revocación y credenciales coturn HMAC. También se ejecuta en el workflow Android de GitHub Actions, junto con la compilación Debug/Release.

## Alternativas de infraestructura

Cloudflare Realtime TURN requiere claves privadas del proveedor y su propia política de uso. La integración del broker ya existe, pero continúa desactivada mientras las variables privadas no estén configuradas. STUN público por sí solo no sustituye TURN en NAT restrictivos.

## Presupuesto operativo

El límite de vídeo configurado por emisor se reparte entre espectadores, con un objetivo agregado de dos flujos ajustados al perfil y al estado térmico. Esto no es una cuota de proveedor: audio, retransmisiones, sobrecarga, credenciales TURN vigentes y tráfico en otros servicios pueden aumentar el consumo. Para una estimación decimal de salida de relay: GB ≈ Mbps medios agregados × horas × 0,45. Por ejemplo, 7 Mbps durante una hora ≈ 3,15 GB de vídeo, sin sobrecarga. Configurar alertas y límites en el proveedor antes de activar TURN de pago. No se han contratado servicios ni activado credenciales en esta revisión.

## Robustez de la señalización
El broker acepta únicamente objetos JSON con tipo de contenido application/json, exige PIN de tipo cadena, valida los lotes ICE completos antes de mutar la sesión y vuelve a comprobar la identidad de espectadores después de leer el cuerpo. La tabla de intentos se limita a 4096 entradas: si se llena de contadores vigentes, se rechazan nuevas entradas hasta su caducidad; no se expulsan contadores activos para evitar reiniciar ventanas de fuerza bruta. No sustituye un límite de tráfico en el proveedor ni evita todos los ataques de disponibilidad.

The browser receiver backs off failed signaling polls while preserving a connected video, and recovers a negotiation stuck in new/connecting after 35 seconds in the foreground. This does not guarantee seamless media delivery during an actual outage. Internal PCM respects volume and mute for newly scheduled samples; already scheduled audio can drain briefly.

**Candidata pública:** el servicio secundario HTTPS https://cinema-zero-signal-production.up.railway.app está conectado al commit `5ea79c2e3611f794c8c8203e0706a73d43e58ee0` de la rama candidata. No se ha sustituido el endpoint anterior de la APK. Se comprueba externamente con `node quality/remote-deployment.mjs https://cinema-zero-signal-production.up.railway.app 5ea79c2e3611f794c8c8203e0706a73d43e58ee0 off`. No confundir TURN de prueba local con TURN de producción; nunca publiques la clave de matrícula ni las credenciales del proveedor.
