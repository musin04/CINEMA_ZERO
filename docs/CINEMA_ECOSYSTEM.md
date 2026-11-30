# Cinema Pro — ecosistema integrado
## Experiencias y límites
- Moments: marcas privadas efímeras del reloj de sala, sin imágenes ni grabaciones.
- Intelligence: presupuestos térmicos, batería, memoria y fan-out WebRTC; adaptación HLS/latencia ya existente. No es IA generativa ni garantía de 60 FPS.
- Continuity: estado autoritativo, recuperación al volver de segundo plano o recuperar red; invitación Companion con PIN y rol de segunda pantalla. No traslada el proceso MediaProjection entre teléfonos.
- Guardian: diagnóstico de servidor existente y Compass local con clasificación de acceso, conexión, fuente, activación, carga y presión; detección de posición congelada tras 8 s, máximo una comprobación cada 30 s, sin comandos de reproducción del grupo. No reinicia automáticamente el decodificador.
- Everywhere: Android anfitrión, navegadores invitados, TV/Cast y Companion existentes. No añade app iOS nativa ni certifica compatibilidad de hardware.
- Zero Config: flujo de sala/PIN existente, guía local contextual y enlace de invitado Companion. No elimina el consentimiento de captura ni la configuración de TURN.
- Offline First: ficheros locales y reproductores LAN empaquetados; no requiere servicios de pago nuevos. YouTube, fuentes externas y LIVE remoto necesitan conectividad apropiada.
- Social: chat existente con conservación de desplazamiento al leer y Moments.
## Validación
CI integral, pruebas de dos dispositivos y cambios de fuente/red, orientación, fondo/primer plano, TV/Cast, 2/8/24 h, consumo y usuarios reales. No se declara producción certificada ni exclusividad de mercado. Sin migración de datos ni activación de TURN.

## Regression hardening
- Compass uses monotonic freshness and invalidates on visibility/page lifecycle; a repeated confirmed stall can rebuild only the local MP4/WebM decoder once per source epoch after an initial state check, never issue group playback controls. HLS/DASH/YouTube and LIVE are not auto-rebuilt by this mechanism.
- Guest playback controls fail closed until explicit authorization is observed. Moments buttons reflect source eligibility and moderation on every accepted room state; timeline redraw is skipped when unchanged.
- Social requests have the existing bounded roomJson deadline and page generation checks; a completed send cannot erase a newly typed draft. These protections do not guarantee that an already accepted server mutation is cancelled.

- Remote LIVE: preserve an explicitly requested audio choice on same-tab recovery when autoplay allows it; fresh/restored pages start silently, explicit exit clears the choice, muted video also suppresses internal PCM. A stale activation cannot restart playback after exit. Manual reconnect respects the cooldown before tearing down the peer. Browser autoplay can still require a gesture.

## Imperial design refinement
The LAN social panel opens non-modally on landscape screens >=560 CSS px when native dialog.show is available; portrait keeps modal sheet. Sticky chat composer, compact panel, larger reaction targets, consistent Compass/Moments surfaces and remote PIN feedback outside the hidden video. Remote status no longer overlays the native bottom transport. Static contract assertions now validate the new audio lifetime rather than require obsolete literal statements. Existing layout matrix extended to cover Compass controls. Physical and actual browser interaction validation remain required.

- Chat header mirrors the existing authorized play/pause action even when a modal sheet is used; there is no second playback state. Responsive Chromium matrix now checks the Compass, landscape chat header and remote PIN/receiver/fullscreen layouts across ten viewport widths (50 cases total).

## Lifecycle refinement
Social sends now await an actual authenticated presence request, even when one is already in flight. Late native play promises and YouTube autoplay errors cannot mark a newer source blocked; intentional aborts are ignored. Explicit Compass retry rebuilds a supported source locally only when current state is fresh. Chat changes modal mode on rotation without moving or discarding its contents and ignores obsolete close events. Added deterministic behavioral tests; actual devices and browser policy remain necessary acceptance gates.

- LAN LIVE PCM respects receiver mute and volume, and pending audio activation is guarded by the active WebRTC generation. Already scheduled audio may last until the short PCM buffer drains. Added audio tests for mute, zero and half volume.

## Imperial reference implementation
The approved concept board is translated into live LAN and remote web CSS: triangular identity, deep violet palette, desktop tool rail, four-tab social panel, source-scoped decorative timeline pins, measured Intelligence state, eight actionable ecosystem tiles, and matching surfaces for remote reception. The concept board is a presentation montage, not a literal runtime screen. No fictional percentages, screenshots of saved content, streaming catalogue, or extra permissions are introduced. Pins never seek or change shared playback. The native Android screens are unchanged by this web iteration. Existing 50-case Chromium suite is extended with ecosystem bounds and target assertions; physical rendering and pixel comparison remain open.

- At 1600 CSS px and above the reference's wide workspace has a dedicated video, chat and Intelligence/Compass column. Below that, cards reflow without changing the existing controls; the desktop chat remains docked instead of opening a redundant modal. The geometry matrix now targets 55 scenarios, including 1648px (reference width). New results pending.

## Approved reference geometry — 1672×941
Measured reference bands: introduction ~17%, player + social ~64%, diagnostics ~17%. Added actual introduction actions, continuous desktop frame, sampled dark violet colors (#0c0918 and #14102e), local volume and caption settings entry, updated native Android/remote palettes and triangular launcher/TV brand. 65 Chromium scenarios include the actual reference width and 1920px. All controls use existing playback and permissions; no invented catalogue, participant photos or content thumbnails. The reference's lower phone mockups are separate views, not stacked simultaneously in the actual player. Physical Android visual parity and pixel comparison remain acceptance gates.

- Native palette applied to the app-owned dialogs, TV, companion, native player constants where present. The mobile menu exposes existing destinations directly and highlights the active one; it does not invent a downloads store. Desktop places the actual local controls alongside playback and overlays only the ready non-YouTube player. Chat reactions precede composition, Moments has its own docked tab, host moderation is accessible as a disclosure. Updated legacy palette assertions to require the new colors and retained the behavioral assertions; no skipped tests introduced.

## Final reference usability checks
Compass starts expanded so its advice is visible, the Intelligence card reports confirmed connectivity and actual pressure alerts without a fabricated score, and Moments retains success/error and host moderation feedback. Long chat messages and blank names are handled safely. Desktop geometry now checks each of the four docked tabs, a long unbroken chat message, the send action, and the measured social column between the player and diagnostics. Focus indicators remain visible. These checks complement the existing 65 scenarios rather than replace them.

## Cross-surface closing pass
The tablet login now scrolls independently on short displays and relinquishes its space when connected; the native TV and tablet share the triangular brand. TV inputs, disabled actions, app-owned dialogs/notices, web access, queue and LIVE/companion surfaces use the Imperial palette. Existing WebView restrictions and playback listeners are untouched. Android system consent, browser-native video controls and actual media images remain platform/content owned. Physical screenshots and real keyboard/TV navigation remain outside the automated geometry evidence.

## Compact access and modal verification
The LAN access gate uses the same SVG mark and scrollable safe-area panel, settings and destructive confirmation remain bounded on short viewports, and remote controls have consistent keyboard focus and disabled styling. The native preview header uses the shared brand, reserves space for the lock, and gives exit/lock 48dp touch targets. The Chromium geometry suite now adds 13 short-height access/settings/confirmation fixtures to the previous 65 (78 cases). Actual Android keyboard and cutout behavior still requires device verification.

## Chat reading continuity
Chat updates are fingerprinted independently of reactions and Moments to avoid replacing unchanged content. If the bounded history removes earlier messages, the first visible surviving row anchors scrolling. New unread messages while reading older entries show a compact catch-up action; selecting the chat clears the room-entry unread indicator, while the catch-up action clears the reading backlog. The test checks geometry and scroll math; physical interaction and browser rendering remain necessary.
