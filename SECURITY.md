# Política y límites de seguridad — CINEMA ZERO 0.2.0
CINEMA ZERO es un prototipo para una **red doméstica confiable**, no un producto de exposición pública.

## Modelo de amenazas
- Cada sala tiene un token aleatorio nuevo de 160 bits. El enlace permite ver el vídeo **y** usar los controles compartidos. Evita enviarlo fuera de tu casa.
- El protocolo local es **HTTP sin cifrado**. Cualquier equipo capaz de interceptar el tráfico de la Wi-Fi podría ver el contenido o enlace. Usa hotspot/WPA2/WPA3 y no emplees redes Wi-Fi públicas.
- El puerto 8765 escucha en todas las interfaces de red disponibles durante una sala. Detén la sesión al terminar. No abras puertos en el router ni publiques túneles.
- El token por sí solo no autentica identidades individuales. No existe control de permisos por invitado ni revocación sin cerrar/reabrir la sala.
- Las órdenes mutables requieren cabecera personalizada y rechazan orígenes ajenos. Esto reduce ataques desde páginas web, pero **no protege de un atacante que conoce el token**.
- La URL HTTPS directa se solicita desde el móvil anfitrión. Verifica que confías en su servidor; puede consumir tus datos móviles. No introduzcas URLs con secretos de acceso.
- No se descifra DRM, no se capturan otras aplicaciones y no se eluden restricciones del contenido.

## Comprobaciones automatizadas
- Acceso sin token denegado.
- Respuestas HTTP Range y errores 416.
- Rechazo de formularios externos sin cabecera de control.
- Rechazo de cabecera Origin de un origen ajeno mediante socket HTTP real.
- Reproducción compartida, estado y revisión.
- Compilación de APK en CI.

## Lo que aún falta verificar en dispositivos
Permisos y servicio en segundo plano para Android 15/realme UI, compatibilidad entre marcas, alcance Wi-Fi, sincronía real, consumo de batería, múltiples usuarios, entradas malformadas y calidad de la retransmisión. El éxito de compilación no demuestra estos escenarios.

## Informe de vulnerabilidades
No publiques enlaces privados, vídeos personales ni secretos en incidencias de GitHub. Para reportar vulnerabilidades del repositorio privado utiliza un canal privado con el mantenedor.

## YouTube Watch Party — 0.4.0

- El modo YouTube **no** proxifica ni descarga audiovisuales; cada navegador usa el IFrame Player oficial de YouTube.
- El contenido, anuncios y datos de reproducción son servidos por YouTube, sujetos a su política de privacidad y condiciones.
- Se usa `Referrer-Policy: strict-origin-when-cross-origin` exclusivamente en salas YouTube, para identificar la página al reproductor (evita el caso típico de error 153).
- El Content-Security-Policy de salas YouTube autoriza únicamente el origen externo necesario para el reproductor oficial. Otras salas mantienen la política restrictiva anterior.
- El identificador de vídeo se valida como una cadena de 11 caracteres permitidos antes de insertarlo en HTML; no se aceptan dominios impostores.
- Ningún archivo YouTube se expone en la ruta `/media/` del servidor local.
- **El invitado necesita Internet real, compartido por tethering, para llegar a YouTube.** No se eluden protecciones DRM ni derechos de contenido.
- Verifica el comportamiento real de YouTube en Chrome Android y Safari iOS: puede existir error por autorrestricción, navegador, HTTP Referer u otras políticas externas.
