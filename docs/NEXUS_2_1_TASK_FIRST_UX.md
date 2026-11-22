# CINEMA ZERO 2.1.0 — Reestructuración de experiencia, no un cambio de tema

Fecha: 22/11/2026 · Versión 2.1.0 · versionCode 22

## Problema que resuelve
En 2.0 la aplicación se había hecho más sobria, pero seguía separando procesos relacionados en cinco pantallas, con bloques largos, formularios locales y de Internet mezclados, un dashboard promocional por encima del trabajo, y una sala web que colocaba la cola y los invitados en dos destinos separados. Se perdía tiempo navegando incluso para iniciar una única sesión.

## Nuevo modelo mental

### Android: cuatro destinos

| Principal | Qué contiene | Qué no contiene |
|---|---|---|
| Inicio | Estado operativo de sesión, botón contextual y dos accesos rápidos; ayuda plegable | Setup técnico, QR gigante, formularios |
| Mi sesión | Secuencia **1 Elegir → 2 Crear → 3 Invitar** sin desmontar formularios | Controles técnicos LIVE |
| Directo | Compartir pantalla local, autorización Android y opciones de conexiones entre redes | Ajustes generales de TV |
| Más | Conexión Wi-Fi/hotspot, receptor y descubrimiento TV, compatibilidad y configuración avanzada | Flujo principal de creación |

El botón principal de Inicio cambia según el estado: **Preparar mi sesión** cuando está detenida y **Invitar a mi sala** cuando está emitiendo.

### Mi sesión: único flujo guiado

1. **Elegir:** selector interactivo Archivo del móvil / Enlace online. Cada opción muestra solamente sus campos. La elección determina la fuente usada al iniciar, evitando que un enlace guardado oculte un archivo local seleccionado. Importación y demo activan Archivo; un enlace compartido activa Online.
2. **Crear:** nombre de sala, iniciar/detener y estado. La transcodificación y permisos siguen en la lógica existente. El botón Continuar permite ir a Invitar; iniciar correctamente la sala abre directamente ese paso.
3. **Invitar:** enlace, código de acceso, QR desplegable, copiar, compartir, entrar como anfitrión, volver a la configuración. Son los **controles originales reubicados**, con sus listeners y referencias mantenidas.

La tecla/gesto Atrás retrocede un paso, y desde el primer paso regresa a Inicio. La etapa actual y fuente escogida se recuerdan; no se reconstruyen los controles al navegar.

### Sala web LAN: cuatro destinos

- **Ver:** vídeo prioritario, controles y accesos rápidos a Mi sala/Directo.
- **Mi sala:** **cola e invitados juntos**, con gestión del anfitrión dentro.
- **Directo:** reproducción WebRTC y controles.
- **Más:** estadísticas, diagnóstico y detalles de fuentes.

Las sesiones que guardaron la antigua pestaña Lista o Invitados se migran a Mi sala. El mismo reproductor y las mismas conexiones WebSocket/WebRTC permanecen montados cuando cambia de vista.

### Visor remoto HTTPS

Al abrir el enlace, el PIN aparece **antes del vídeo**. El escenario se muestra solo tras una entrada correcta y vuelve a ocultarse al salir, evitando desplazarse a través de un reproductor vacío.

## Invariantes y seguridad

- No se modifican las claves, validación del PIN, MediaProjection, DRM, configuraciones STUN/TURN, protocolos HTTP/WebSocket, almacenamiento o políticas de Internet.
- No se crean copias funcionales de botones; se reubican los `View` existentes, conservando listeners y referencias.
- Proveedor remoto Railway sigue teniendo implementación independiente, sin auto-despliegue desde este merge; issue #21.
- Compatibilidad de archivos y posibilidad de retransmitir audio interno siguen dependiendo del dispositivo y la app origen.

## Validación exigida

- CI completo: Java, compilación Android Debug/Release, pruebas de reproducción, señalización remota, PIN, orientación, cola y diagnóstico.
- Test estructural: cuatro destinos Android y web, tres etapas, selector de fuente, formulario PIN primero, navegación sin destruir la sesión.
- Test comportamiento: acceso rápido Mi sala/Directo, lista y participantes visibles juntos, sin crear segundo WebSocket; escenario remoto aparece al entrar y desaparece al salir.
- Prueba física aún necesaria antes de llamar a la UX definitiva: Android de 320, 360, 412 y 600 dp; teclado, orientación, escala de fuente grande, TalkBack, listas largas, invitado fuera de Wi-Fi y cambios de sesión mientras LIVE está activo.

## Nota de despliegue

El artefacto de CI es una APK Debug instalable, cuya firma puede variar. GitHub Releases la publica al completar un pipeline de main exitoso. Una release firmada estable requiere el keystore del propietario.