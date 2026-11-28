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
