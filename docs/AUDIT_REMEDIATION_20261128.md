# Audit remediation — 2026-11-28

Base: feat/cinema-pro-ecosystem-20261128, 2147fe8db13b501393e6b9c066d34cb1fdb20348.

| Finding | Candidate implementation | Evidence required |
| --- | --- | --- |
| F1 | IPv6 /64 normalization, IPv4 mapped normalization, bounded per-scope counters and keyed overflow, distributed room failure budget, host warning | HTTP integration and production proxy configuration |
| F2 | Per-room random-key HMAC-SHA256 with constant-time verification | HTTP concurrency regression and performance measurement |
| F3 | Android Keystore AES-GCM for persisted session credentials and migration, close cleanup | Instrumented tests and real-device recovery |
| F4 | Disable automatic public Debug APK distribution, retain owner-controlled Release signing | Owner certificate, signed upgrade and release approval |
| F5 | One same-host HTTPS redirect for APK, cache expiry, forward certificate lineage support on API 28+ | Signed upgrade, negative redirect and signing tests on devices |
| F6 | Instrumentation, coverage report, source-contract labeling, LAN browser E2E registered in quality inventory | CI execution, coverage thresholds and further behavioral replacement |
| F7 | LAN browser test exercises actual chat and layout with real HTTP room | Incremental CSS/JS modularization and visual/device regression |
| F8 | Bounded local diagnostic events in key Activity/service catch paths | Remaining catch review and diagnostic behavior verification |

Security tradeoffs: a distributed PIN attack may temporarily block new joins to the attacked room; established sessions are not revoked by that budget. Shared overflow buckets can throttle colliding clients. Trusted proxy IP mode requires the ingress to replace incoming X-Real-IP and prevent direct bypass. Do not enable it without confirming those conditions.

No merge, production deployment, signing credential change or APK release is authorized by this record. Historical Debug releases are unaffected. Previously installed Debug builds signed with unrelated certificates cannot be upgraded in place using the owner Release key. Custom update hosting must meet the requirements in STABLE_UPDATES.md.

Validation: run the existing quality verifier and Android build/Lint in CI, run connectedDebugAndroidTest and createDebugAndroidTestCoverageReport with an emulator, then verify signed upgrade using scripts/verify-signed-upgrade.ps1. The LAN browser test requires Chromium and the compiled JVM fixture. Source checks are not equivalent to behavioral tests.

All 13 physical evidence entries from quality/contracts.json remain unverified until real observations are recorded with commit, device and OS. No production certification is claimed. Outstanding: CSS/JS and Activity decomposition, remaining diagnostics, coverage thresholds/mutation testing, real-device and TURN/Cast measurement, accessibility, privacy policy, external review, release strategy. Do not mark this candidate commercially ready based on code changes alone.


## Second remediation iteration

- Candidate version 3.2.13 / code 47 permits a higher-version signed upgrade from 3.2.12 / 46; it does not guarantee certificate compatibility.
- Source-separated HTML: five ordered CSS files, five ordered script fragments, template and generator; initially byte-identical, then three redundant rules removed and chat layout tokens consolidated. Remaining cascade debt is deliberate pending actual browser evidence.
- MainActivity delegates palette/widgets, invitation seal and media inspection. Other application responsibilities remain in the Activity.
- Core policies have JaCoCo thresholds (85% line, 80% branch per selected class) and nine targeted compiled mutation cases. This is not whole-app coverage.
- Instrumented Android tests now exercise Main, owner controller, TV and real LAN WebView; Firefox/WebKit jobs complement Chromium. Runner AVD creation and execution use explicit matching paths.
- More Android nonfatal diagnostics, authenticated broker aggregate counters, interval WebRTC packet loss, ADB raw measurement script, privacy notice, quick start and physical validation runbook. No device evidence is invented.
- Owner-controlled signed candidate build can be run locally using the existing authorized signing environment. No keystore was created, rotated or uploaded.
- Full production, physical, independent-review and legal/privacy publication gates remain open. No merge or deployment performed.


## Third remediation iteration — controllable source work

- Reviewed exactly one additional synthetic historic Keystore fixture; the secret policy still rejects any unmatched location.
- Fail-closed sensitive preference type handling and test; broker timer, room cleanup and admin polling limit.
- QR and LAN scan workers bounded to one running and one pending job; stale lifecycle results invalidated.
- CSS override count reduced to 1,135 (13 additional exact redundant declarations removed); budget enforced. Remaining legacy cascade requires visual validation before broad restructuring.
- Eight additional pure JavaScript policies moved to importable source modules (15 total). The generated offline LAN response remains one document.
- Source-only validation: adaptation policy test executed independently (131,085 assertions, 128 trajectories, 32,768 samples); generated policy functions and browser script parse checked. No full Android build or physical evidence claimed.
- Update certificate policy isolated from Android, Cast bearer canonicalization, TV invitation ambiguity rejection and concurrent LAN access tests.
- JaCoCo expanded to all canonical JVM contracts; 24 compiled targeted mutants configured. No measured aggregate coverage or mutation pass count yet.
- Programmatic input labels and keyboard tabs added; LAN browser regression includes label and navigation assertions. Physical accessibility remains a separate gate.
- Maintenance documentation consolidated. No changes to main, deployment, signing material or physical certification.


## Fourth remediation iteration

- Verified the previous candidate `47fc6f9e` with eight passing Android instrumentation tests and a successful Firefox job. WebKit LAN passed but its synthetic remote WebRTC video failed to arrive; the matrix remains mandatory.
- The next Android CI run on `3db66ad3` confirmed 24/24 compiled mutation cases, the expanded JVM tests and receiver resilience. It stopped later at an outdated textual QR contract, now aligned with the actual controller.
- Receiver-owned media stream merges independent audio/video track events and ignores late callbacks after closing. The ICE-connected WebKit failure is not claimed resolved until the real test succeeds.
- Reviewed the additional historical synthetic fixture and generate fresh test tokens at runtime. Secret scan protections remain enabled.
- LAN invitation checks keep one running and one pending job; direct media share parsing is tested independently.
- 12 ordered browser implementation fragments and 20 independently importable policies. The concatenated runtime has the same evaluation order. No functionality removed.
- No signing, production deployment, merge or physical certification was performed.

- LAN LIVE now also merges independent media tracks; bounded early ICE and explicit cancellation of frame callbacks and data channels prevent stale receiver work. Source tests retain the previous stale-callback checks and add mixed-track cases.
- Browser test mocks support keyboard listeners; WebKit synthetic capture fixture keeps the source paintable and requests frames where supported. The actual decoded-frame requirement is unchanged and aggregate RTP counters aid diagnosis if it still fails.

## Fifth remediation iteration — targeted fixes and evidence

Baseline `68d7a04f`: GitHub Android CI completed the 82 automated contracts and JVM coverage step, then failed Android Lint (44 errors, 224 warnings). The first reported error was RECORD_AUDIO permission handling in InternalAudioCapture. Firefox and Android instrumentation passed. WebKit passed the real LAN browser test but its remote native WebRTC test timed out: no decoded frames and no outbound RTP packets in the failure snapshot. These are execution results, not quota errors.

- `bea73d2c`: explicit runtime recording permission, capture-generation ownership, bounded PCM read handling and independent JVM regression in the canonical inventory. PcmCaptureLoopTest was compiled and executed locally with javac/java successfully; Android-specific integration is not certified.
- `86f3628b`: removed seven adjacent, identical CSS declarations (1,135 to 1,128); synchronized generated HTML and tightened the existing CSS budget. No selectors, priority values or layout values changed. Full visual matrix remains pending.
- `a16793e6`: separated Android share-intent parsing from MainActivity; added instrumented valid and malformed intent cases. No new permission, exported component or navigation route. Device execution remains pending.
- `baa9eb00`: retain complete Android Lint failure reports in logs and a seven-day CI artifact, without ignoring errors or bypassing the existing gate.
- `cd5a583e`: signal the browser's installed local SDP instead of the earlier createOffer snapshot; update the existing viewer mocks with an assertion covering engine normalization. This is a targeted negotiation improvement, not evidence that the WebKit failure is resolved.

The local environment could not resolve github.com for a full checkout and lacks the Android SDK/Gradle toolchain. The branch was modified through authenticated GitHub API calls. Full CI, remaining Lint remediation, WebKit media verification, wider Activity/JS/CSS decomposition, mutation expansion, measured performance and physical/owner-signed release gates remain outstanding. No main merge, production deployment, release, signing material change or physical certification.

## Broker signaling reliability — ICE acknowledgements and SDP validation

- Number host ICE candidates per authenticated viewer, retain them until a cumulative acknowledgement of a previously delivered sequence, reject future/malformed acknowledgements, and keep the queue bounded. A repeated host batch is idempotent even after acknowledgement; overflow rejects the entire request rather than silently truncating it.
- The current web viewer advances its acknowledgement only after the corresponding candidate is successfully applied to its current PeerConnection. Early sequenced ICE waits at the broker until the answer is installed. Disconnection resets the sequence. Legacy unsequenced broker responses retain their existing handling; existing browser tabs should reload on deployment of the new server/viewer pair.
- Reject invalid answer types, missing SDP headers/transport attributes, mismatched offered media sections/formats/MIDs, and conflicting replacement answers before committing any candidate or error. This is structural validation, not a substitute for the WebRTC stack's semantic and cryptographic verification. Identical host answer retries are permitted.
- Integration tests cover lost responses, retries, malformed and cross-peer ACKs, overflow, and atomic invalid batches. Real-browser tests discard one upstream response containing ICE and require replay plus acknowledgement and decoded video. Docker and Compose explicitly include the new module. No production deployment or change to signing credentials was performed.

## Candidate P0 signaling/security closure

- Guest offers receive the same structural checks as answers; exact retransmissions are idempotent and conflicting descriptions are rejected. Guest ICE retries are deduplicated and candidates are checked against offered media sections. A successful status without an explicit JSON acknowledgement is not treated as delivered.
- The Android bridge reserves capacity before consuming a native batch, keeps its retry queue on transport failure, and reports unrecoverable peer failures rather than silently dropping a batch. Native queue exhaustion retires the peer so existing recovery can renegotiate. The bounded policy is part of the canonical JVM inventory.
- Extended candidate PR checks now include resolved release dependency scanning against OSV, redacted history scanning, isolated non-root container and real local TURN relay. Previous candidate evidence: 172 dependencies, zero OSV findings; nine reviewed synthetic scanner matches, zero unresolved findings; container smoke succeeded. No production deployment or independent security certification claimed. Updated browser fixtures use pinned Chromium for TURN and full Chromium headless for the isolated WebKit sender; decoded frames and relay-to-relay route checks remain mandatory.

## Android and LAN architecture — focused components

- MainActivity delegates ecosystem navigation and room creation views through typed actions, preserving owner-only native launch, guest reachability checks and staged invitation controls. RemoteControlActivity delegates authenticated HTTP and styling; the transport fences stale cookie installation with a session epoch.
- ShareService delegates private room construction/asset loading and notification channel/actions, keeping generation, foreground service, projection and recovery ownership. A prepared server is closed on startup failure and unpublished demo files are cleaned.
- RoomHttpServer delegates media transport, HTTP framing/form/origin handling and nine authenticated control handlers. The outer route/session gate and in-handler authorization, source epoch and lock checks remain unchanged. Tests now exercise the HTTP protocol directly and use the exact media signer owned by the server, including stale URL rejection. No functional or visual removal is intended.
- The isolated emulator release rehearsal now distinguishes an already-uninstalled debug app from a real uninstall failure; positive install, signed upgrade and rejection checks are unchanged. Latest full validation must be evaluated against the current commit, not inferred from earlier green runs.

## TV and browser separation / critical behavioral gates

- TV delegates bounded authenticated HTTP and mDNS discovery, with main-thread callback epochs and unconditional HTTP connection cleanup. Native playback and WebView layout remain owned by the Activity.
- Browser seek gesture controller owns its mutable state; source/page/decoder epochs still fence stale gestures. The generated LAN page remains a single response and the source parity test is retained.
- CSS: 1128 → 1078 important declarations. Only earlier declarations with the same selector, identical conditional context and property, and a later important declaration with a conservative literal value supported by target engines were removed. The winning declarations and their order remain unchanged. See CSS proof inventory; physical screenshot equivalence is not certified by the static proof.
- Additional coverage thresholds: ICE delivery, owner-only loopback routing and bounded media copy (90% lines, 85% branches per class). Targeted compiled mutation inventory expands from 24 to 39; results must be confirmed by CI. The extra mutants target real security and resource invariants, not source-text-only failures.

## Concurrency, cancellation, LIVE pacing and accessibility

- Provider imports use CancellationSignal, interrupt ownership, asynchronous input close and a bounded cancellation pool. Destroyed activities detach their host references. A provider that disregards all cancellation cannot be forcibly terminated safely; no unlimited replacement threads are created.
- Native display changes are coalesced; conversion cancellation cleans the abandoned output even on native exceptions. PCM sender backlog is capped at 19,200 bytes (200ms PCM16/48kHz mono); browser scheduled audio at 250ms. These are queue budgets, not measured end-to-end latency.
- Remote signaling aborts obsolete authenticated fetches, retains independent leave/initial join cleanup and allows the next poll while outbound ICE retry is pending. No change to room credentials or media UI.
- Private LAN PIN gate makes the background inert, traps keyboard Tab and restores selected navigation focus after authentication. Remote chat supports Escape and returns focus without disrupting video. Real-browser tests exercise these transitions. Full assistive-technology/device validation and long-duration memory profiling remain physical acceptance tasks.
