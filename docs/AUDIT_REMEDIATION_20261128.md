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
