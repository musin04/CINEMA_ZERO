# CINEMA PRO — Candidate acceptance

## Scope
PR #56 only; main is not merged. PR #54/#55 are ancestors. PR #52 tablet scroll and flexible header are implemented. PR #51 updater and remote chat were selectively integrated; its native TV/audio differences still need separate comparison. PR #53 is an audit, not a feature patch. No production deployment, paid TURN service, signing key or stable update manifest is enabled.

## Reproducible checks
Run node quality/verify.cjs --candidate from a clean checkout. Preserve the report and APK checksum; use the CI artifact for precisely that commit. Debug APK verification does not imply stable signing. The tests include real HTTP authentication/concurrency, JVM room state, browser scripts, Chromium layout, chat and updater regressions.

## Physical evidence
Run scripts/collect-device-evidence.ps1 on Windows with ADB and an authorized device. Arguments: -Apk candidate.apk -Commit FULL_SHA -OutputDirectory evidence-2h -Minutes 120. Use 480 and 1440 minutes for 8h and 24h. The collector reads battery, memory and CPU; it does not install or inspect private data, prove installed binary identity, or measure playback FPS or latency. Compare the installed APK and certificate separately. Missing observations remain missing. Review local artifacts before sharing.

For each required check record schema 1, exact commit and apkSha256, environment physical, synthetic false, named reviewer, and checks with id/status/device/os/scenario/startedAt/finishedAt/measurements/artifacts. Artifact file names are relative to the report directory and each requires SHA-256. Run node quality/physical-evidence.cjs evidence.json FULL_SHA candidate.apk. See the validator for exact measurement fields. Even success returns productionCertified false and requires human review. Never use fixture reports as device evidence.

| Area | Acceptance |
|---|---|
| Phone/tablet/TV | Android 8+ through current versions, realme 11 Pro+ Android 15, D-pad focus, TalkBack, 200% font, rotation, IME, split screen |
| Playback | 2/8/24h with 1/2/4 viewers; crashes, restarts, unexpected disconnects, frame loss and session continuity |
| Media quality | Local startup <2s, sustained 30 FPS if hardware permits, LAN latency <300ms median, sync p95 <250ms, loss <1% in favorable conditions |
| Resources | Compare CPU/PSS/battery/thermal with baseline; measure frame stats from receiver, not generic UI rendering counters |
| Network | Wi-Fi loss, switching networks, reconnect <5s after restoration, direct and relay ICE on independent networks |
| UX | Five new users, no instructions, full workflow and observed blockers |
| Distribution | Real signed update preserving data and signer; reject wrong signer, downgrade and tampered package |
| Cast | Actual Chromecast/Android TV, playback and bidirectional controls |
| Browsers | Chromium, Firefox, Safari real browser interaction; full screen, keyboard and chat |
| Security | Independent review, dependency/CVE scan and licenses, proxy/HTTPS and network exposure |

## Production infrastructure discrepancy
On 2026-11-28 Railway inventory showed cinema-zero-https on an embedded Function Bun image, not linked to the candidate GitHub repository. The active service had no configured TURN or stable update manifest variable names. cinema-zero-signal had root /remote but no deployed revision. Repository changes are not deployed backend changes. Migration should use isolated staging, verified health/API, real TURN relay, resource limits and a rollback plan before switching invitations. No keys are recorded here.

## Remaining release blockers
Full current-SHA CI; physical evidence and measured performance; native TV/audio comparison from PR #51; browser end-to-end coverage beyond current fixtures; independent security and dependency review; signed-upgrade validation and controlled backend migration; owner approval. Do not merge simply because the automated candidate gate is green.


## Architect acceptance pass
- Direct private Debug ARM64 prerelease: manual Android CI dispatch on the exact candidate branch with publish_direct enabled, only after the read-only CI job succeeds; separate write-scoped job rebuilds, checks and publishes without using Actions artifacts. It does not publish on pull requests, enable the stable feed or access signing secrets. Repository must remain private. An existing tag/draft is never overwritten.
- GitHub actions pinned to verified Node 24 commit hashes. Gradle/JDK/runtime versions are intentionally unchanged.
- Windows signed-upgrade preflight: scripts/verify-signed-upgrade.ps1 -Apk candidate-release.apk -ExpectedSigner OWNER_CERT_SHA256. It pulls only the installed base APK for comparison and deletes the temporary copy. It does not install or validate retained data.
- Remote advanced options export aggregate WebRTC receiver metrics and can explicitly force TURN if configured; RTT is not glass-to-glass latency. No IP, SDP, PIN or token is exported. Relay mode is a diagnostic, not default behavior.
- Extended browser workflow exercises actual Firefox and WebKit engines with local synthetic media, including keyboard, chat and fullscreen. WebKit on Linux is not Safari on a physical Apple device. Screenshots are locally hashed, not pixel-compared to the original concept board.
- OSV audit resolves Android production Maven and bundled JS dependencies and fails on advisory findings, network or incomplete results. It is not a full independent penetration test or license/SBOM review.
- Railway secondary service connection failed with repository access denied. Owner must authorize the private repository in Railway, then pin the reviewed SHA; keep current production endpoint until candidate /health, chat and TURN acceptance succeed. No credentials or paid services added.

The candidate version is advanced to 3.2.12/46 to permit a genuine upgrade from 3.2.11/45 with the legitimate signer. The physical collector verifies the installed base APK SHA-256 against the supplied APK before collecting, records CPU/PSS/battery/thermal/process data without zero-filling unavailable samples, and still requires human interpretation. Browser autoplay must not delay signaling: a pending audio resume is now non-blocking, with stale peer and explicit exit regression tests. Firefox/WebKit results remain subject to actual CI.

The first live OSV run resolved 174 packages and returned one advisory on transitive Guava 33.3.1-android (GHSA-xxph-c9ww-hj94 / CVE-2026-102554). Added a targeted Android dependency constraint to 33.7.2-android, the maintainer's patched version. The next resolved-classpath scan and Android build must confirm the fix and compatibility; no claim that application exploitability was established.

Physical evidence inventory now includes separate 2/8/24h gates with observed 1/2/4 viewers, real TURN relay, physical Safari/Firefox, TalkBack and TV D-pad, and human-reviewed approved Imperial reference. Five first-time participant records must contain anonymous unique IDs and complete room/invite/join/play/chat/exit tasks without assistance. Use docs/physical-evidence-template.json as an empty template, not proof. Validator still returns productionCertified false and requires human review. Device labels were linked with labelFor; physical accessibility acceptance remains pending.

### CI teardown and direct beta follow-up
Chromium integration previously passed its functional scenario but failed final profile removal with ENOTEMPTY. Teardown now observes signal exits, waits for forced termination, retries transient filesystem errors and emits PASS only after cleanup. Added a real child-process regression and profile removal test. Direct-beta dispatch now skips the mandatory Actions artifact uploads in its prerequisite Android job; it still runs all tests and Debug/Release builds. No downgrade of test assertions or automatic publication on PR events. Owner-triggered dispatch remains necessary.

### Incremental architecture and session expiry
Seven pure policies (source context, access feedback, timeline moments and chat scroll) now have a source module under web/room/policy.cjs. Run node quality/watch-modules.cjs --write after changing it. The generated functions stay inline in watch.html: no extra network request, no change to LAN authentication or existing runtime. The contract detects drift. This is the first extraction, not a complete decomposition of the UI. Remote peer expiry and host grace are enforced on request rather than only periodic pruning, with real HTTP clock tests. Keep the existing three-hour remote room TTL; 8/24h physical playback scenarios are LAN or deliberate room renewals, not a claim that one remote room survives its security expiry.

### Quota-independent private beta and deployable broker
An explicit candidate-branch push with [publish-private-beta] now invokes the existing direct-beta workflow without requiring the unavailable workflow-dispatch API. It performs the shared candidate gate, Debug and unsigned non-debug Release builds, ARM64 verification and private immutable prerelease publication. The repository must remain private; no PR event/main/stable release may publish through this route. The marker is used only on an explicitly requested test build. The remote broker has an explicit non-root Dockerfile and a real container smoke job. Verify a deployed candidate with node quality/remote-deployment.mjs HTTPS_ORIGIN FULL_SHA on|off; the checker rejects stale protocol, unexpected stable feed, missing viewer, or unauthenticated room creation. A passing health check proves configuration, not actual TURN connectivity. Railway permissions remain required; no production traffic is switched.

### Public repository transition
GitHub visibility is now public. Direct ARM64 Debug betas still require an explicit canonical-branch [publish-public-beta] marker or owner dispatch; publication checks public visibility, the full candidate gate and a redacted reachable-history scan, never uses production signing secrets and remains a prerelease. The already published beta at 5ea79c2 is the matching APK for the secondary Railway service pinned to that SHA. The service was deployed successfully after the visibility change; the new acceptance job verifies the public HTTPS response and exact origin, with TURN expected off. The old default endpoint is unchanged until real provider connectivity is confirmed. Real local coturn/relay tests are separate from physical independent-network and production provider acceptance; no paid TURN account is provisioned. The history scanner cannot recover unreachable/deleted commits, other forks, past release assets or prove absence of all secrets. Its logs deliberately contain counts only.

Public history audit on 28 November: seven generic-api-key matches were inspected at the exact immutable commits/lines: synthetic Java host-switch room identifiers (2), fake Cloudflare fetch responses (2), REPLACE_WITH_ example value (1), and RFC 6455 example nonce (2). Reviewed coordinates only are recorded in quality/reviewed-git-fixtures.json; all future commits, different paths/rules/lines and malformed matches are unreviewed and block release. No raw values are printed. This does not certify secrets in unreachable history, release files or third-party systems. HTTPS verification of the deployed Railway candidate and an actual isolated coturn relay-to-relay WebRTC video test both passed on b834180. Production TURN remains off.

### Physical feedback: LAN chat split workspace (2026-11-28)
Screenshots from Android Chrome revealed a real bug: a non-modal landscape dialog still covered the video, and a portrait modal hid controls and composer. The viewer now reserves the room panel rectangle in the fullscreen root before laying out video; landscape reserves a right column and portrait a lower region. Normal mobile chat enters a CSS-only split workspace without requesting native fullscreen; closing restores the previous view. Native fullscreen chat stays within the same root. The same authenticated room DOM is moved, not recreated. Compact heading, horizontally scrollable tabs, independently scrolling message feed, pinned composer, and VisualViewport keyboard accommodation. Real Chromium layout tests now check no video/transport overlap, long message history, control hit areas, pane switching and reduced keyboard viewport. Physical Android confirmation remains required.

### Build reproducibility and external 3.2.11 review
The backup exclusion from the older review is already present; no old patch was reapplied. Official Gradle 8.11.1 Unix/Windows scripts and Wrapper JAR, pinned distribution digest and external integrity check added. Android CI, direct beta, production signing, dependency inventory and Codemagic now use the same Wrapper. Both Debug and Release Lint run before publication/signing; no lint baseline or global suppression added. README repository links normalized. Owner signing material remains excluded, no signing secret was accessed. MainActivity decomposition deferred until device-backed regression tests. New CI must pass before declaring lint clean.
