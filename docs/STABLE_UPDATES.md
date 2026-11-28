# Stable updates — candidate only

Imported the updater from PR #51 into Ecosystem with a scrollable UI and archive version-name verification. The channel is disabled by default. It requires an authorized HTTPS host for the owner-signed non-debug APK and CINEMA_ANDROID_UPDATE_JSON on the existing signaling deployment. No tokens or private GitHub credentials are shipped. No server deployment or stable publication is performed by this commit.

The app checks package, increasing version code, exact manifest version name, byte count, SHA-256 and the installed signing identity. API 28+ additionally permits a forward-only extension of Android's verified single-signer certificate lineage; older devices and multi-signer packages require the exact signer set. Android's installer remains the final authority. Android retains installation consent; no silent updates or uninstall. The FileProvider exposes only the private update cache. Direct distribution requires REQUEST_INSTALL_PACKAGES; review distribution-store policy before any store release.

Physical acceptance remains mandatory: genuine owner-signed upgrade preserving data, wrong signer, wrong package, downgrade, corrupt APK, download cancellation, offline feed, rotation and enlarged font. Historical public Debug APKs are not a production signing identity; the candidate branch disables automatic Debug distribution. Never replace a legitimate certificate or enable the feed to point at a Debug APK.

## Download hosting

The feed endpoint itself does not follow redirects. An APK URL must use HTTPS on port 443, with no userinfo or fragment, and may redirect at most once to the exact same host and port. Cross-origin redirects, HTTP downgrade and further redirects are rejected. GitHub Releases download URLs typically redirect to another host and are therefore not compatible with this updater directly. Use an owner-controlled HTTPS origin that serves the APK directly (or uses one same-origin redirect); do not introduce a wildcard trust exception. A custom feed domain requires a deliberate deployment/configuration change; this patch does not provision one.

The private update cache is pruned when opening/checking the screen and before downloading; files less than 24 hours old may remain available to Android's installer.
