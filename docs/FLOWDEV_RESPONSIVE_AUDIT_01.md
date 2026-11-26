# FLOWDEV — Responsive audit 01
Baseline: main @ 379f9e8d18fc4264f231b1cc673cb8267b8640b6 (3.2.11, versionCode 45).
Scope: inventory and first bounded correction; no production release or version bump.

## Source evidence and risk register
- Android TabletCompanionActivity: form directly in vertical root without scrolling; fixed-height back button and title. Short windows/IME/font scaling can hide controls. Candidate fix: weighted ScrollView, mutually exclusive form/WebView visibility, content-height header. Added three static assertions in existing multidevice contract. Actual Android geometry remains unverified.
- MainActivity: navigation scroll and API 30+ system-bar insets already present; audit all tab/step states, source dialogs, QR (235dp fixed), long strings, font scaling and keyboard. Do not redesign existing identity.
- NativePlayerActivity: portrait multirow controls, landscape horizontal strip (116x48dp). Verify fit, track selectors, skip glyph alignment, subtitle dialogs, focus and playback continuity. Fixed dimensions are risk candidates, not reproduced failures.
- CinemaDialog: scroll container and 520/600dp width cap; test height, IME and long content in short landscape and split screen.
- RemoteControlActivity: scroll/insets present; check control card wrap, long session title and focus.
- TvRoomActivity: fixed 365dp sidebar in wide mode, fixed 265dp stage otherwise; verify focus, overscan, small-window and fullscreen behavior.
- app/src/main/assets/watch.html: multiple responsive CSS generations, fullscreen and live/chat modes. Audit effective cascade and all navigation sections: room, source/PIN, playback, Live Share, chat, queue, participants, settings, diagnostics, companion/TV. No blanket overflow hiding.
- remote/watch/index.html: separate CSS and viewport without viewport-fit=cover; stage close/status positioned with fixed offsets. Validate cutout/landscape, long headers and PIN gate, then correct only demonstrated failures.
- Existing player-responsive.test.cjs runs 40 layouts across 280–1440px, portrait live and theater; it does not cover every application section, remote viewer or native geometry. Existing quality/verify.cjs integrates shared candidate contracts and separately marks physical evidence not verified.

## Proposed acceptance matrix (not executed)
Web: 280x653, 320x568, 360x800, 393x852, 430x932, 568x320, 740x360, 844x390, 1024x768, 1440x900, 1920x1080; 200% zoom and keyboard-only. Android: 320/360/393/430dp phones, compact-height landscape, split screen, 600/840dp tablets, TV D-pad; font scales 1.0/1.3/2.0, IME open/closed. Real cutout and TV overscan checks separate.
For every reachable screen/state: no unintended horizontal page overflow, no clipped/overlapping actionable elements, all actions reachable with keyboard/touch/scroll, minimum 48dp native / 44 CSS px for core actions, preserve aspect ratio in contain mode, focus visible, no video restart or scroll displacement when opening chat, typing or rotating (where continuity supported). Preserve IDs, security gates, existing tests and all features. Verify loading/error/empty states, long names/messages and reconnect.
Capture screenshots and geometry assertions with Chromium; use Android instrumentation or real devices for native views. Run shared candidate gate and APK build for exact head SHA. No quality-absolute claims. Do not merge or publish without owner authorization. CI success alone does not establish physical acceptance.

## Next iteration
Define state/viewport matrix and extend deterministic browser geometry to remote viewer and all navigation sections before broader CSS changes. Prioritize confirmed regressions and report each fix with reproduction and evidence.
