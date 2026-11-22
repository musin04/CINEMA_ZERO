# CINEMA ZERO 3.1.1 — corregido «Reproducir» desactivado

## Causa confirmada
La sala compartida se crea en pausa y con `guestControlsAllowed=false`.
El receptor Android TV ejecutaba `playButton.setEnabled(guestControls)`.
Por eso, después de entrar correctamente con el PIN, el botón «Reproducir
sala» permanecía **deshabilitado** hasta que el anfitrión cambiara un permiso
que antes solo se exponía en una sección web poco visible.

El reproductor web también deshabilitaba «Play» para invitados cuando
la sala estaba pausada, sin explicar cómo recuperarlo.

## Comportamiento corregido
1. El anfitrión abre **Salas → Abrir mando para reproducir** (botón visible
   debajo del QR/PIN) y puede pulsar Play, Pausa y gestionar la cola.
2. El mando del anfitrión incluye **Permitir controles de invitados**,
   con confirmación explícita; los cambios pasan por el endpoint protegido
   `POST /api/permissions/:token` con credencial de anfitrión.
3. El receptor Android TV tiene **Play accionable tras unirse con PIN**:
   - Si el anfitrión habilitó los controles, el botón controla la sala.
   - Si la sala ya está en reproducción, permite **activar solo el
     reproductor local** sin enviar comandos compartidos.
   - Si la sala está pausada y los invitados no tienen permiso, muestra
     instrucciones exactas para iniciarla desde el móvil.
   - Antes de ingresar con PIN o cargar vídeo, explica que falta conexión.
   - El mando físico de la TV utiliza las mismas reglas de autorización.
4. En la web, tras la autenticación, el botón Play no queda eternamente
   gris cuando falta permiso: al tocarlo muestra una explicación. Si el
   anfitrión ya inició la película, activa el reproductor local como antes.

## Seguridad y calidad
- No se ha cambiado el valor predeterminado `guestControlsAllowed=false`.
- Nadie recibe `ownerSecret`, y el receptor TV no puede enviar
  `/api/control` sin permiso.
- Los invitados solo pueden controlar sala tras autorización explícita,
  que se puede revocar desde el móvil anfitrión.
- Políticas de Play/TV separadas en `PlaybackControlPolicy` con 11 escenarios
  JVM: sin PIN, sin vídeo, permiso concedido, sala pausada, TV local y WebView.
- Pruebas Node de rutas, permisos y botón Play; pruebas anteriores de
  seguridad, Cast, PIN, cola y WebRTC permanecen en CI.

Limitación: las pruebas automatizadas no sustituyen una prueba física
en Android TV, Chromecast y distintos navegadores. Las APK automáticas
siguen siendo Debug y requieren una firma coincidente para actualizar
sin reinstalación.
