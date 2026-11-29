# Broker capacity and network transport (F05/F06)

## Security boundary
Android cleartext remains enabled for dynamic private LAN IPs, Cast and user-selected HTTP media. Android domain-config cannot express private IPv4 CIDR ranges. The built-in HTTPS broker domain explicitly rejects cleartext. The application separately validates credential-bearing HTTPS requests and LAN room endpoints, disables LAN proxying/redirects and keeps owner credentials on loopback. LAN guest PIN/cookies are still cleartext on the trusted local network; this is not end-to-end LAN encryption. Physical Cast, TV and LAN acceptance remains required.

## Capacity evidence
Run `node remote/test/broker-load.test.mjs` from the repository root with Node 22+. It starts isolated broker processes, uses synthetic client IPs only through the fixture's trusted-proxy mode, and never contacts the production server or external TURN. It fills ten rooms and forty peer slots, verifies overload responses, runs twenty waves of fifty concurrent polls, reuses guest slots, drains rooms and checks cold restart. The printed JSON includes request latency percentiles, RSS, heap, loop delay and errors. It is a short signaling capacity regression, not a long-duration test or a TURN/media throughput benchmark.

Keep the production defaults (ten rooms, four guests per room, three-hour room TTL) until repeated representative measurements and physical media tests justify a change. Process restart currently invalidates all room credentials; host must create a new room. Do not deploy multiple independent replicas behind a load balancer without session routing/shared atomic state, TTL, rate limiting, ICE ACK consistency and TURN revocation design. Assess durable storage only if measured availability/capacity requirements require it. No infrastructure changes in this patch.

## Recuperación y limpieza

La candidata intenta crear una nueva sala cuando el servidor confirma la pérdida de la anterior antes de su vencimiento local. La invitación y el PIN cambian; no es continuidad de una sesión perdida. Los reintentos son acotados y respetan un enfriamiento de 60 s ante HTTP 429. La revocación Cloudflare admite hasta tres intentos y 128 operaciones pendientes; si se agotan, los contadores agregados permiten detectar el fallo. La caducidad de credenciales sigue siendo la última defensa. No se garantiza revocación inmediata ni recuperación de las mismas credenciales tras reiniciar el proceso.

La ruta Android de HLS/DASH inyecta un cliente HTTPS con DNS que devuelve directamente las direcciones públicas verificadas, proxy desactivado y redirecciones controladas. El harness JVM conserva un adaptador independiente. El listener LAN sigue escuchando para permitir cambios de interfaz, pero rechaza pares con direcciones públicas antes de asignar un trabajador. Esto no cifra HTTP ni impide que una red local no confiable observe tráfico. No habilitar reenvío de puertos ni compartir invitaciones en redes públicas.

Se fija OkHttp 5.3.2, en lugar de 5.5.1, porque esta última exige compileSdk 37 y el proyecto mantiene API 36. La aceptación requiere compilación, Lint, inventario de dependencias y regresión HLS/DASH; no se cambia el SDK para resolver una dependencia aislada.
