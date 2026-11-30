# CINEMA PRO — Aviso de privacidad (candidata)

## Qué procesa la aplicación

Cinema Pro permite compartir contenido voluntariamente con participantes de una sala privada. No necesita una cuenta de usuario para una sala LAN. La selección de un archivo, los enlaces, el nombre de sala y la configuración se procesan para reproducir y sincronizar contenido. Las invitaciones incluyen credenciales de acceso; compártelas únicamente con personas de confianza.

- En Wi-Fi local, el anfitrión sirve vídeo, estado y mensajes por HTTP LAN. El tráfico LAN no está cifrado por HTTPS. Utiliza redes de confianza.
- LIVE Share requiere consentimiento de Android para capturar pantalla. El micrófono y el audio interno se habilitan por elección y están sujetos a permisos y restricciones del sistema. Detén LIVE cuando no quieras compartir.
- La conexión remota usa señalización HTTPS y WebRTC; un proveedor TURN configurado puede retransmitir tráfico cifrado y procesar metadatos de conexión (incluidas direcciones IP y tiempos). El operador del alojamiento puede disponer de registros propios.
- Los mensajes, presencia y credenciales de una sala remota son efímeros y se mantienen en memoria durante la sesión, con límites y expiración. Las credenciales de recuperación locales se guardan cifradas mediante Android Keystore.
- Los archivos importados y las preferencias permanecen en almacenamiento privado según la función. Puedes eliminar los datos de la aplicación mediante los ajustes de Android; esto elimina también preferencias y salas.
- Los diagnósticos internos son locales y acotados. El usuario decide si copia o exporta un informe. No se afirma que exista un servicio de telemetría anónimo ni que el alojamiento carezca de registros.

## Servicios externos

Las fuentes multimedia externas, Google Cast, el proveedor de alojamiento y TURN pueden tener sus propias condiciones y prácticas de datos. Cinema Pro no controla las políticas de esos terceros. El actualizador consulta un endpoint HTTPS y verifica identidad, versión, hash y firma de la APK.

## Control y publicación

El anfitrión puede finalizar la sala, detener el acceso remoto y moderar o vaciar el chat. Los permisos de Android se gestionan desde Ajustes. No publiques invitaciones ni informes que contengan información personal.

Este aviso describe el diseño de la candidata, no es una política legal certificada. Antes de distribución comercial, el responsable debe completar identidad y contacto de privacidad, proveedores y sus retenciones reales, bases y finalidades aplicables, transferencias, derechos y procedimiento de solicitudes. No publicar como política definitiva hasta confirmar estos datos.
