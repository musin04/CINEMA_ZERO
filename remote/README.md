# Cinema Cloud Zero

El anfitrión Android comparte LIVE mediante WebRTC. El broker conserva la identidad de la sala, autoriza a sus participantes e intercambia señalización y chat. Con una ruta ICE directa, el vídeo, el audio y el canal PCM viajan entre los dispositivos. Una sala LAN funciona también sin Internet.

## Modalidades

| Modalidad | Estado y transporte | Uso |
| --- | --- | --- |
| Cloudflare | Un Durable Object SQLite por sala. Un objeto aparte coordina la admisión y los presupuestos. HTTPS y WebSockets con hibernación. | Infraestructura remota principal. Cada entorno Wrangler crea sus propios objetos. |
| Node y Docker | Una instancia Node 22.13 o posterior con SQLite en modo WAL y almacenamiento persistente. API HTTPS detrás de Caddy. | Autoalojamiento y recuperación portable. La base admite un proceso de broker por volumen. |
| Coturn | Credenciales temporales HMAC y relé UDP/TCP propio. | Redes que necesitan relé y cuentan con infraestructura propia. |
| Cloudflare Realtime TURN | Concesiones temporales, presupuestos y revocación del proveedor. | Optativo mediante configuración explícita del operador. |

Ambos adaptadores ejecutan `broker.mjs`, `signaling.mjs` y `room-storage.mjs`. Los clientes antiguos conservan las rutas HTTP de protocolo 2. Los clientes nuevos negocian capacidades en la respuesta de creación o acceso.

Android envía una clave de idempotencia UUIDv4 al crear la sala y conserva el intento cifrado hasta recibir la invitación. Durante dos minutos, los reintentos autenticados obtienen la misma sala, propietario y PIN, incluso después de un reinicio. Si el anfitrión cierra la sala, un reintento tardío en esa ventana recibe HTTP 410.

## Costes y capacidad

El perfil `CZ_RELAY_MODE=zero-cost` usa STUN de Cloudflare y excluye la emisión de credenciales de su TURN comercial, incluso con las claves del proveedor presentes. El tráfico directo depende de las redes de los participantes. Ante un NAT que exige relé, el usuario puede necesitar coturn propio o una configuración autorizada del servicio comercial. Cloudflare documenta STUN gratuito y una franquicia de 1.000 GB compartida por TURN y SFU, con 0,05 USD por GB de salida adicional. [Tarifas de Realtime](https://developers.cloudflare.com/realtime/turn/faq/)

En Workers Free hay 100.000 solicitudes de Worker al día y un límite de CPU de 10 ms por invocación. En Durable Objects Free se incluyen 100.000 solicitudes y 13.000 GB-s diarios, cinco millones de filas SQLite leídas y 100.000 escritas al día. El almacenamiento total es de 5 GB con un máximo de 1 GB por objeto. Las alarmas, llamadas RPC, escrituras de índices y confirmaciones también consumen recursos según las reglas del producto. Estas cifras corresponden a la consulta del 1 de diciembre de 2026. [Workers](https://developers.cloudflare.com/workers/platform/limits/) · [Precios de Durable Objects](https://developers.cloudflare.com/durable-objects/platform/pricing/) · [Almacenamiento por objeto](https://developers.cloudflare.com/durable-objects/platform/limits/)

El anfitrión y el espectador consultan el estado al recibir una revisión. Con el socket en reposo conservan un latido HTTPS de aproximadamente 20 segundos. Una conexión presente durante 24 horas generaría unas 4.320 consultas de presencia, más las operaciones reales de la sala. Es un cálculo de capacidad. La cuota efectiva depende también de la actividad de las demás salas, los índices, las alarmas y los reintentos. Un anfitrión admite cuatro espectadores por defecto según su capacidad de codificación. `CZ_ROOM_PEERS` permite reducirla. Solo Node permite imponer una capacidad global de instalación con `CZ_MAX_ROOMS`.

## Configuración

- `PUBLIC_ORIGIN` fija el origen HTTPS canónico. Para Workers puede usarse el subdominio gratuito asignado por Cloudflare o un dominio propio. Debe declararse por separado en staging y producción. Los sockets y las claves de sesión quedan vinculados a ese origen.
- `CZ_ENROLLMENT_KEY` autoriza la creación de salas. Android recibe la clave por entrada explícita del anfitrión y limpia el campo.
- `CZ_STATE_SECRET` es un secreto independiente de al menos 32 caracteres que cifra los registros y autentica los identificadores de sala. En Workers es obligatorio. Node genera `state/cinema.sqlite.key` con permisos de propietario cuando se inicia por primera vez sin esta variable. Una copia de recuperación necesita la clave original.
- `CZ_MIGRATION_KEY` habilita los comandos privados de transferencia. Utiliza un valor independiente, largo y aleatorio. Al retirarlo se cierra esa capacidad.
- `CZ_ROOM_IDLE_SECONDS` define la retención desde la última actividad del anfitrión. El valor predeterminado es 86.400 segundos y se renueva. Un anfitrión ausente durante 45 segundos se indica como desconectado. Los espectadores vencen a los 60 segundos de inactividad. La pestaña puede volver a entrar con la invitación.
- `CZ_STATE_FILE` cambia la ruta de SQLite en Node. La modalidad explícita `:memory:` está destinada a pruebas efímeras.
- El origen de distribución Android predeterminado es `https://cinema-cloud-zero.pruebafera1.workers.dev`, sincronizado con `remote/cloudflare/wrangler.jsonc`. Se puede sustituir explícitamente con `-PcinemaPublicOrigin=https://<origen-aprobado>`, incluida la instalación anterior para reversión. Un origen LIVE elegido o guardado previamente por el usuario se conserva; para adoptar Cloud Zero en una instalación existente, selecciona el nuevo origen en los ajustes de LIVE remoto. El canal de actualizaciones permanece vinculado al origen de la compilación y verifica paquete, versión, firma y SHA-256.

### Wrangler y pruebas locales

Desde `remote/cloudflare`, usa `npm ci`, `npm test` y `npm run check`. El último comando utiliza `wrangler deploy --dry-run --env staging`. Para desarrollo, `npm run dev` levanta Wrangler local. Los valores privados de desarrollo se introducen en un archivo excluido de Git, `.dev.vars.staging`. En el panel del entorno autorizado, configura las claves como secretos y el origen como variable. Mantén la cuenta en Workers Free para el perfil gratuito. El workflow de Cloud Zero empaqueta y ejecuta pruebas locales, con permisos de lectura.

La prueba `npm run test:browser` abre la invitación en Chromium contra Wrangler local por HTTPS, verifica las confirmaciones WSS y corta el socket para comprobar la entrega por HTTP. También traslada una sala de Workers a Node y de vuelta a Workers después de escribir en Node. Requiere Chromium y OpenSSL.

### Verificación de producción Cloudflare

Mantén la rama de producción y el directorio `remote/cloudflare` seleccionados en Workers Builds. El comando de compilación es `npm ci`. Para identificar la revisión real en `/health`, configura en el panel el comando de despliegue:

```sh
npx wrangler deploy --var CZ_DEPLOYMENT_COMMIT:$WORKERS_CI_COMMIT_SHA
```

Workers Builds proporciona el SHA completo del commit. Los secretos de ejecución se configuran exclusivamente en Production > Runtime variables and secrets; no se necesitan en el entorno de compilación ni en Git. No rotes la clave de estado de una instalación con salas persistidas sin un procedimiento de recuperación.

Después de que Workers Builds confirme el despliegue, comprueba el SHA esperado desde la raíz del repositorio:

```sh
node quality/remote-deployment.mjs https://cinema-cloud-zero.pruebafera1.workers.dev SHA_COMPLETO_ESPERADO off
```

Sustituye `SHA_COMPLETO_ESPERADO` por los 40 caracteres de la revisión aprobada. El workflow Cinema Cloud Zero también acepta ese valor mediante la entrada manual `production_commit` cuando el workflow esté disponible en la rama predeterminada. Se comprueban HTTPS, identidad de revisión, origen, recursos del visor, canal de actualización y rechazo de creación anónima y orígenes ajenos; no se crean salas ni se requieren secretos. La prueba real con un anfitrión Android y un espectador de otra red sigue siendo necesaria.

### Docker y coturn

Desde `remote`, copia `.env.example` a `.env` y protege el archivo con permisos de propietario. Configura el dominio público, el origen y una clave de matrícula aleatoria. Caddy atiende TCP 80/443 y UDP 443. `docker compose config -q` comprueba la configuración. `docker compose up -d --build` inicia señalización y HTTPS. El volumen `cinema_state` conserva la base y su clave. El contenedor corre como usuario sin privilegios con raíz de solo lectura.

Para habilitar coturn propio, configura `TURN_AUTH_SECRET`, `TURN_URLS`, `TURN_REALM` y `TURN_PUBLIC_IP` y arranca con `docker compose --profile relay up -d --build`. El servicio incluido requiere Linux con IP pública, TCP/UDP 3478 y UDP 49160–49200. Caddy sobrescribe la IP de origen para los límites de admisión. Mantén el puerto interno de señalización en la red privada de Compose. La red del VPS tiene sus propias tarifas.

### Relé gestionado

Para emitir credenciales comerciales se requieren `CZ_RELAY_MODE=managed`, `CF_TURN_KEY_ID`, `CF_TURN_API_TOKEN` y presupuestos positivos. Configura `CZ_RELAY_GRANTS_PER_DAY`, `CZ_RELAY_SESSION_GRANTS`, `CZ_RELAY_BUDGET_BYTES` y `CZ_RELAY_GRANT_BYTES`. `CZ_RELAY_SESSION_BYTES` permite un techo de reserva por sala y día. La reserva global y la de la sala se confirman juntas. El cambio de día usa UTC. El valor predeterminado de `CZ_TURN_TTL_SECONDS` es 900 segundos. La configuración comercial y coturn son alternativas.

La sala mide los bytes de los pares ICE de tipo relé que comunica el navegador. El anfitrión puede consultar el agregado con `GET host/usage`. Los contadores del cliente y los bytes reservados para cada concesión tienen un margen distinto al de facturación del proveedor. Una credencial ya emitida puede transportar más tráfico que su reserva. Agotar el presupuesto detiene concesiones nuevas. El modo gratuito mantiene desactivado el TURN comercial. Un fallo del proveedor permite continuar con STUN. [Generación y revocación de credenciales](https://developers.cloudflare.com/realtime/turn/generate-credentials/)

## Persistencia y recuperación

Las mutaciones se confirman después de la escritura SQLite. Los tokens de autorización se verifican por resumen criptográfico, el PIN se verifica mediante HMAC y cada registro se cifra con AES-256-GCM. La sala conserva 64 mensajes, los cursores de entrega y un historial acotado de identificadores de operación. Los paquetes de señalización pendientes caducan a los dos minutos. Las confirmaciones retiran candidatos pendientes. Las alarmas cierran las salas abandonadas y liberan su almacenamiento. El PIN y el token del navegador se guardan en la sesión de la pestaña. Android cifra el punto de recuperación del anfitrión con Android Keystore.

Un socket usa un ticket de un solo uso, válido durante 30 segundos, transmitido como subprotocolo. Cada participante puede tener una revisión pendiente de confirmación. Las revisiones siguientes se agrupan hasta que el cliente aplica la lectura HTTPS. Si el socket se interrumpe, el cliente usa HTTP y reintenta con espera creciente. La pérdida de señalización puede coexistir con un flujo P2P todavía activo. Tras perder una negociación, los participantes vuelven a intercambiar SDP e ICE. Android requiere consentimiento válido para iniciar una nueva captura.

## Exportación, migración y reversión

1. Prepara la implementación destino con el mismo `CZ_STATE_SECRET`, su propio acceso administrativo y el mismo origen público previsto. Mantén rutas de administración HTTPS independientes para cada instalación durante la transición. Un operador necesita el identificador de cada sala que transfiere. El identificador se encuentra en la invitación. Conserva los secretos en el gestor de la plataforma.
2. En la terminal administrativa, inyecta `PUBLIC_ORIGIN` y `CZ_MIGRATION_KEY` del origen. Ejecuta `node remote/transfer.mjs freeze ID` y después `node remote/transfer.mjs export ID sala.cinema`. Una sala congelada responde HTTP 423 a los clientes. Si hay una operación en curso, espera a que termine y repite la congelación. El archivo exportado está autenticado y cifrado. El comando requiere un nombre de archivo nuevo.
3. En el destino, usa las variables administrativas correspondientes y ejecuta `node remote/transfer.mjs import ID sala.cinema`. La importación rechaza una sala ya existente, una clave equivocada, un archivo alterado o caducado. La sala importada conserva la congelación del origen. Enruta el origen público aprobado al destino y ejecuta `node remote/transfer.mjs thaw ID` allí. El propietario debe volver a estar presente para que entren los espectadores.
4. Si reviertes antes de aceptar cambios en el destino, dirige el origen público al anterior y descongela allí. Si el destino ya ha recibido cambios, congélalo y exporta su estado más reciente. Restaura ese archivo en una instalación compatible vacía, conmuta la ruta y descongela la sala restaurada. Mantén un único escritor por sala. Para copia de seguridad consistente de un volumen Node completo, detén el proceso y copia el volumen entero con su clave.
5. El broker anterior a Cloud Zero guardaba sus salas únicamente en RAM y carecía de exportación. Durante la primera adopción, deja terminar esas sesiones en el servidor original. Las invitaciones nuevas se crean en Cloud Zero. Si cambias de dominio, el anfitrión debe elegirlo expresamente y los espectadores deben recibir la nueva URL.

## Uso en Android

Inicia LIVE con el consentimiento de Android y habilita el acceso remoto en los controles habituales. Comparte en privado la invitación con el PIN en su fragmento. El flujo de invitación, el chat, los controles de reproducción y el acceso LAN conservan su interfaz. Detener explícitamente la sala cierra las sesiones y retira sus credenciales. Para evaluar redes que exigen relé, verifica el par ICE seleccionado y los fotogramas decodificados en dos dispositivos en redes independientes.
