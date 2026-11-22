# CINEMA ZERO 1.6 · Salas Live Share entre redes

**Estado del código:** implementación candidata de señalización por HTTPS + WebRTC con TURN coturn. **No hay un servidor público real desplegado por este repositorio**. Sin servidor con IP pública, DNS y credenciales configuradas no hay conexión remota real. La aplicación conserva LIVE Share LAN como alternativa.

## Arquitectura

- Anfitrión Android (ShareService + LiveRtcHost): MediaProjection y permiso Android del usuario; se registra con una clave privada de matrícula `CZ_ENROLLMENT_KEY` de al menos 32 caracteres en el backend HTTPS.
- Señalización de una sola instancia Node 22: memoria con salas efímeras (máximo 10 salas, 4 invitados por sala, hasta tres horas), PIN 6 cifras + identificador de sala 160 bits, tokens de portador aleatorios de 256 bits, límites de longitud y tasa de solicitudes.
- Caddy obtiene certificado TLS de ACME y expone HTTPS/443 y redirige desde HTTP/80.
- coturn con autenticación REST HMAC-SHA1 y credenciales de 60 minutos. `TURN_AUTH_SECRET` permanece **solo** en el servidor (nunca APK o web).
- Invitados: navegador HTTPS en `/watch/ID#pin=######` con WebRTC directo o TURN (según ICE). Vídeo/sonido van por SRTP/DTLS entre anfitrión y espectador; el servidor HTTPS retransmite solo SDP/ICE, no imágenes ni PCM.
- El anfitrión solo efectúa conexiones HTTPS salientes, sin abrir puertos ni configurar NAT en el móvil.
- YouTube y ficheros compartidos por HTTP LAN no se convierten en retransmisión remota automáticamente: esta función es **LIVE SHARE**.

## Requisitos reales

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

- El navegador remoto recibe un token de espectador solo tras introducir el PIN; el PIN llega por POST HTTPS. Los tokens no se escriben en el almacenamiento del navegador.
- La clave privada de matrícula se introduce manualmente en la app y se borra del campo tras enviarse. **No es una clave de acceso público**: solo la conoce el titular del servidor.
- Una misma IP tiene límites de creación/intentos de PIN; el servidor también limita salas y espectadores. No sustituye un WAF, ni detección de ataques distribuidos.
- Una sola instancia Node mantiene la información en memoria: un reinicio elimina todas las salas y credenciales. No escalar horizontalmente sin almacenamiento compartido y coordinación.
- La conexión WebRTC no es perfecta: en redes corporativas puede requerirse TURN/TLS por 443, que **no está configurado** en este compose (coturn ofrece UDP/TCP en 3478). Este despliegue no es un servicio TURN/TLS 443 universal.
- El proveedor coturn puede generar tráfico de salida facturable. Monitoriza consumo y límites; el código no instala límites de gasto externos.
- El servidor no graba el vídeo. Los espectadores reciben lo que Android permite mostrar/capturar, nunca DRM o `FLAG_SECURE`.
- No afirmes que una conexión interred funciona porque el backend responde a `/health`. Hay que demostrar ICE y vídeo entre **dos redes reales**.

## Pruebas automatizadas

`node remote/test/integration.test.mjs` valida la máquina de estados en memoria, autorización, PIN, máximo de espectadores, SDP/ICE, respuesta, revocación y credenciales coturn HMAC. También se ejecuta en el workflow Android de GitHub Actions, junto con la compilación Debug/Release.

## Alternativas de infraestructura

Cloudflare Realtime TURN ofrece un servicio gestionado y una franquicia gratuita considerable, pero requiere una cuenta, claves API y facturación del proveedor y **no usa el mismo contrato `static-auth-secret` de coturn**. No configurar un endpoint de Cloudflare con el secreto de coturn: debe implementarse una integración explícita con su API de credenciales. STUN público por sí solo no sustituye TURN en NAT restrictivos.
