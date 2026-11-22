# CINEMA ZERO 3.1.0 — AURA Premium UI

## Referencia visual aprobada
La referencia es el collage violeta de cuatro pantallas verticales y una
horizontal (portada con sala de cine, dispositivo, QR, recuperación y reproductor).
La implementación traduce esa dirección al diseño **Android nativo**, sin
incrustar fotografías del mockup ni producir controles falsos.

**Paleta:** fondo #0C0718, tarjetas #19112B, acento #B95BFA,
texto #F8F1FF, estado correcto #59E09F. Son diseños independientes
para el host, el mando Cast, Android TV, navegador invitado y Media3.

## Detalles implementados
- Cabecera de marca con símbolo Play violeta, wordmark «CINEMA ZERO» y
  menú contextual accesible desde la corona.
- Gran portada de sala de cine renderizada **offline**, sin red, librerías
  nuevas ni bitmap externo. Botón «Ver juntos» con gradiente violeta.
- Tres tarjetas funcionales y separadas: **Vídeo local**, **Enlace**,
  **Demostración**, reutilizando los flujos ONE TAP validados.
- Navegación inferior en cuatro secciones «Inicio», «Salas»,
  «Actividad» y «Perfil» (la lógica interna de las pestañas antiguas se conserva).
- Invitaciones: icono de confirmación, QR real generado a partir del enlace
  privado, PIN de **seis cifras** real, «Compartir invitación» y
  «Gestionar sala». Las opciones técnicas permanecen bajo un desplegable.
- El estado «¡Sala creada!» solo aparece cuando la sala realmente está
  emitiendo. En espera se muestra «Preparando tu sala».
- Mando: selector de Android TV realmente conectadas, Cast mediante rutas
  oficiales; no se inventan dispositivos de la imagen.
- Reparación: vista propia con etapas derivadas de la detección de fallo;
  no promete mejorar calidad si el sistema no ha realizado tal acción.
  Recuperación LAN y reintentos seguros siguen las reglas 3.0.
- Reproductor Media3, Android TV, icono, banner, invitado WebView y
  página remota adaptados a la paleta violeta.
- Ajustes de insets para Android 15+, tarjetas con objetivos táctiles
  adecuados y recursos vectoriales sin animaciones continuas.

## Seguridad, compatibilidad y límites
Se conservan PIN, secretos del anfitrión, control de sala, Cast, Media3,
WebRTC LIVE Share, HLS/DASH, chat, cola, subtítulos y todas las restricciones
Android. No se incorporan servidores, trackers o recursos remotos nuevos.

La imagen de referencia es una propuesta gráfica (no un archivo Figma
editable con medidas y assets). Las pantallas se han recreado de forma
fiel en jerarquía, colores, controles, escala y estilo, pero **no son una copia
pixel-perfect certificada**, pues tamaños, barras del sistema, contenido real
y hardware varían. No se ha validado aún visualmente en todos los tamaños
de teléfono ni se han hecho pruebas físicas de Cast/Android TV.

La CI exige las pruebas funcionales anteriores, el nuevo contrato visual,
compilaciones Debug por ABI y Release R8. El instalador de GitHub sigue
siendo Debug firmado para pruebas, no una Release firmada para tienda.
