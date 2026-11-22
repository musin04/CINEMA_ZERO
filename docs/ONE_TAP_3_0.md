# CINEMA ZERO 3.0 — ONE TAP / descubrimiento y recuperación

## Uso
- La pantalla Inicio muestra un único botón **Ver juntos**, la situación actual,
  y dos accesos sencillos a salas y pantallas. Las opciones avanzadas permanecen
  en Mi sesión, Directo y Más, sin retirar ninguna capacidad.
- Ver juntos permite elegir un vídeo del móvil, pegar enlace HTTPS/YouTube o
  usar el vídeo de prueba. La importación se realiza en un hilo de fondo; cuando
  termina, se valida el formato y se inicia automáticamente la sala sin exigir
  navegar por las etapas. MKV/TS siguen requiriendo la conversión local
  H.264/AAC existente, sujeta a recursos y compatibilidad.
- Si ya existe una sala, Ver juntos invita primero a continuar con ella en vez
  de destruirla. Cambiar de contenido requiere confirmación explícita.
- Los errores muestran instrucciones de red, archivo o acceso en lenguaje claro.

## Dispositivos detectados
- Al crear sala mediante ONE TAP, su identificador de enrutamiento se anuncia
  automáticamente por mDNS durante **cinco minutos**. No se difunde el PIN ni
  la credencial de anfitrión; el receptor exige PIN para unirse. El botón
  anterior de publicidad manual sigue disponible; una red que bloquee mDNS
  aún requiere QR o enlace.
- Android TV: solo se listan receptores conectados de verdad y se habilita
  Continuar únicamente cuando notifican READY o PLAYING. No se anuncia una TV
  como compatible solo por estar en la misma red.
- Cast: se consulta el selector oficial de Google; la detección pasiva ocurre
  solo con la pantalla del mando visible. El acceso Cast aparece al existir
  una ruta real o sesión conectada, sin afirmar que el vídeo se haya decodificado
  hasta que el receptor responda.
- Las tablets invitadas pueden seguir usando Companion con sus permisos y PIN.
  No se confunden con receptores de vídeo.

## Autorecuperación acotada
- El mando reintenta iniciar sesión y consultar el estado con backoff de
  1/2/4/8/12 s; cancela los reintentos cuando la pantalla no está activa.
- Si la IP privada local cambia y el anfitrión **mantiene el mismo token de
  sala**, el mando cambia a esa IP y vuelve a autenticarse. No acepta dominios,
  direcciones públicas ni tokens ajenos.
- El Inicio actualiza el enlace/QR de invitación cuando cambia la dirección;
  avisa para volver a compartirlo. No puede obligar a clientes externos que
  conservan una URL antigua a seguir una IP nueva automáticamente.
- El QR se calcula en un hilo de fondo, evitando hasta 193600 escrituras de
  bitmap en la interfaz; el resultado obsoleto nunca reemplaza al más nuevo.
- La aplicación no modifica ajustes Wi-Fi sin permiso, no elude PIN ni
  restricciones DRM. El control real de calidad de WebRTC/Media3 no se
  sustituye por promesas de transcodificación o TURN inexistentes.

## Validaciones
CI JVM/Node existentes, pruebas unitarias de política de recuperación,
ABI split, firma de APK Debug y compilación Release R8. Las pruebas de
conexiones reales, apagado de pantalla y Chromecast se realizan en hardware.
