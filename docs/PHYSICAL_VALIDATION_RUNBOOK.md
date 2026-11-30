# Physical validation and release gates

Use a test installation and the exact non-debug, owner-signed candidate. Preserve the existing certificate and verify the installed APK identity before measuring. Do not uninstall the production app to resolve a signer mismatch.

## Windows / ADB

Connect an authorized test phone over ADB. Run the existing preflight:

```powershell
.\scripts\verify-signed-upgrade.ps1 -Apk .\candidate.apk -ExpectedSigner CERTIFICATE_SHA256
```

This checks the old/new APKs without installing them. A real upgrade still requires installation in place on the test phone and confirmation that settings, retained data and room behavior are preserved. Record the result; do not mark data retention as passed from preflight alone.

Measure on the phone during actual playback:

```powershell
.\scripts\collect-physical-metrics.ps1 -Commit FULL_COMMIT_SHA -Apk .\candidate.apk -Output .\metrics.json -Seconds 7200 -Interval 30
```

ADB sampling collects raw battery level, charging state, process PSS, CPU and thermal data where the device exposes them. Unknown values are not zero. Battery evidence requires an unplugged/noncharging run (wireless ADB where appropriate), controlled brightness, temperature and workload. Use a separate camera/timestamp experiment for glass-to-glass latency; RTT is not that measurement.

## The 13 observations

Use docs/physical-evidence-template.json. Every entry requires real device model/OS, scenario, start/finish time, measurements and SHA-256 evidence artifacts.

| Observation | Test procedure |
| --- | --- |
| Device matrix | Low-end and recent phone, tablet, Android TV; cover API 26–36 where available |
| 2/8/24 h playback | Independent runs with 1, 2 and 4 viewers; count failures and resets |
| Reconnection | Interrupt Wi-Fi, recover same session, time actual recovery |
| Energy/CPU/memory | Host and guest samples, FPS, dropped frames, end-to-end video and sync latency |
| Usability | At least five first-time participants, unassisted: create, invite, join, play, chat, exit |
| Signed upgrade | Same authorized signer, higher version, actual retained data after in-place upgrade |
| Chromecast | Real receiver: discover, cast, pause/seek, stop, reconnect |
| Remote TURN | Independent networks, forced relay, video and audio; export local WebRTC metrics |
| Browsers | Real Safari/Firefox plus Chromium and Android WebView where available |
| Accessibility | TalkBack, 200% font, focus visibility, D-pad on TV, chat and main actions |
| Imperial reference | Human comparison with approved design and checksum of reference |

Validate report integrity with `node quality/physical-evidence.cjs report.json FULL_COMMIT_SHA candidate.apk`. This validates structure, checksums and thresholds; it cannot prove the observations occurred. An independent human reviewer must still sign off.

## Publication

Use the protected production-signing environment with the existing authorized certificate and expected digest. Do not enable the stable feed until all gates pass. Direct signed APK distribution is the chosen candidate channel; a future Google Play build needs a separate reviewed update strategy. Use a gradual, opt-in rollout with rollback planning (Android does not permit normal version-code downgrades).
