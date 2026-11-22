# CINEMA ZERO 2.5 — Google Cast seguro y continuidad verificada

## Objetivo y arquitectura

CINEMA ZERO conserva el servidor LAN autónomo, PIN, reproductor Android Media3,
Android TV, mando Android, tablet Companion, chat, cola y LIVE/WebRTC. Añade envío
**Google Cast real** con el selector oficial de receptores y el
**Default Media Receiver** de Google, sin receptor personalizado alojado por el
propietario.

El móvil es el servidor de medios y el mando. El dispositivo Cast está en la
misma LAN y descarga el vídeo desde el móvil por HTTP, con un permiso efímero.
Es distinto de MediaProjection, Miracast y de la actividad Android TV que debe
instalar CINEMA ZERO. Un televisor sin Google Cast requiere receptor externo.

## Cómo usarlo

1. Instalar CINEMA ZERO 2.5 en el anfitrión Android, con Google Play Services
   para Cast, y mantener el móvil y Chromecast en la misma red Wi-Fi.
2. Crear sala privada con **MP4 o WebM compatible** (o fuente HTTPs directa
   reconocida en esos formatos). El archivo no debe estar protegido por DRM.
3. Abrir Inicio → **Ecosistema** → mando y tocar el icono **Google Cast**.
   Elegir el receptor disponible y permitir que complete la conexión.
4. La APK pide al servidor local un enlace temporal de vídeo autorizado para
   Cast y utiliza la API oficial `RemoteMediaClient.load` para transferirlo
   con el tiempo y estado `playing` de la sala. Los controles móviles
   reproducir, pausar, buscar, repetir y siguiente conservan la autoridad de
   sala y la envían al receptor.
5. Para invitados Android TV no Cast, utilizar **Continuar en TV**: ahora solo
   acepta un receptor que informe Media3 READY/PLAYING, y el mando diferencia
   «Traspaso solicitado» de «Confirmado por TV».

## Seguridad del acceso Cast

- La ruta `POST /api/cast/:token` exige **cookie PIN válida**, secreto del
  anfitrión `X-Cinema-Owner`, cabecera `X-Cinema-Control` y origen verificado.
- `action=issue` crea un ticket aleatorio de 256 bits, con duración máxima
  de **cuatro horas**, asociado a `sourceId` y `sourceEpoch`.
- Solo sirve `GET /cast/:token?ticket=...&source=...` y `HEAD`/preflight
  válido, con soporte HTTP Range. Esta ruta **no devuelve el PIN ni la clave
  del anfitrión**. El enlace Cast es una credencial portadora: no se comparte
  públicamente, no se añade al QR del invitado y caduca.
- Solicitar un ticket nuevo revoca el anterior; cambiar de película invalida
  su binding de origen. `action=revoke`, desconectar Cast o cerrar la sala
  invalidan la concesión (la desconexión puede requerir que la app vuelva a
  estar en primer plano para detectarla).
- No habilita vídeos de YouTube protegidos, DRM, DASH o HLS segmentado con
  sesión privada. No elimina anuncios ni restricciones de aplicaciones origen.
- La reproducción LAN sigue siendo HTTP; se debe usar una Wi-Fi de confianza,
  evitando redes públicas o aisladas. El acceso de un Cast al servidor es
  no autenticado con cookie y se autoriza **exclusivamente** por ticket efímero.

## Continuidad, errores y límites físicos

- La sala sigue teniendo un reloj autoritativo y fuente fija. Selección Cast:
  carga el vídeo con su posición actual y envía controles sin reiniciarlo
  innecesariamente. Durante sesiones largas, el receptor puede pedir nuevas
  partes del archivo; el permiso caduca a las 4 h y puede necesitar reconectar.
- El reloj Cast se reconcilia con el de sala cuando la APK está en primer
  plano. No se garantiza sincronización perfecta, menos aún con una red lenta.
- **Android TV propio**: su heartbeat se basa en Media3 READY/PLAYING/LOADING/
  ERROR; marcar como principal una TV en LOADING o ERROR está prohibido.
  La confirmación aparece solamente al recibir `playing` desde el receptor.
- Una pausa desde el mando físico Cast puede no sincronizarse inmediatamente
  con otros participantes. El anfitrión móvil debe conservar la autoridad de
  sala. Se necesita validar esta transición físicamente antes de prometer
  sincronización bidireccional completa.
- Google Default Media Receiver es de Google: puede requerir conexión a
  Internet para iniciar y no permite personalizar la interfaz. El móvil LAN
  debe ser accesible desde el Chromecast; hotspots con aislamiento cliente,
  firewalls o VPN pueden impedirlo.
- Se requiere validar físicamente MP4 H.264/AAC, WebM en receptores concretos,
  reconexión, apagado de pantalla, pérdida de Wi-Fi, streams largos, mando,
  consumo y proyección. **Las pruebas GitHub no prueban hardware real.**

## CI y despliegue

La CI incorpora `CastTicketsTest`, `CastHttpTest`, integración JVM existente,
pruebas de navegador, contratos Android TV y compilaciones Debug/Release.
Los tests de red verifican que invitado no puede emitir tickets, los bearer
se invalidan, las respuestas tienen CORS, HTTP Range/HEAD y los bytes del vídeo
coinciden con los originales.

La APK automática de GitHub utiliza **firma Debug**. Un release firmado de
forma estable necesita clave privada del propietario guardada fuera del
repositorio y configurada en el flujo de firma privilegiado. **No se generan
claves privadas en el código ni se publican secretos.**

La señalización HTTPS externa de Railway sigue desvinculada de GitHub
(issue #21). No se despliega ni modifica producción ni se contrata TURN de
forma automática porque requiere control de credenciales y gastos.

## Parche 2.5.1 — control bidireccional del receptor (código y tests)

- El mando Android detecta transiciones de reproducción/pausa y saltos de posición reportados por Google Cast, y los propaga a la sala exclusivamente con la sesión y el vídeo actualmente vinculados.
- Cada evento incluye revisión autoritativa, identificador de fuente y epoch. `SharedRoom.castCommand` los compara bajo el mismo bloqueo que los comandos. Un evento antiguo devuelve HTTP 409 en vez de sobrescribir decisiones recientes de invitados/anfitrión.
- Se ignoran buffering, la primera muestra, saltos causados por reconexión, correcciones de deriva enviadas por el móvil y cambios de versión/fuente.
- Eliminada la llamada duplicada a `syncCast()`; duración informativa de tickets corregida a cuatro horas; antes de cargar vídeo se consulta la fuente más reciente para evitar peticiones obsoletas.
- Nuevas pruebas JVM `CastReceiverEventsTest` y `CastReceiverControlTest`; también se mantienen los tests existentes y la compilación Android en GitHub Actions.
- **Sin comprobación física:** esto no prueba que todos los modelos de Chromecast notifiquen los cambios exactamente igual. Se necesita ensayo con el mando físico y varios reproductores.
- **Sin HLS/DASH privado a Cast:** el receptor de Google no accede automáticamente al proxy LAN protegido por PIN; no se anuncia compatibilidad no implementada. Tampoco se cambian TURN ni las claves de firma de producción.
