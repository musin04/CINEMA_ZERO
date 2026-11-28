# Stable updates — candidate only

Imported the updater from PR #51 into Ecosystem with a scrollable UI and archive version-name verification. The channel is disabled by default. It requires an authorized HTTPS host for the owner-signed non-debug APK and CINEMA_ANDROID_UPDATE_JSON on the existing signaling deployment. No tokens or private GitHub credentials are shipped. No server deployment or stable publication is performed by this commit.

The app checks package, increasing version code, exact manifest version name, byte count, SHA-256 and exact signer set against the installed package. Android retains installation consent; no silent updates or uninstall. The FileProvider exposes only the private update cache. Direct distribution requires REQUEST_INSTALL_PACKAGES; review distribution-store policy before any store release.

Physical acceptance remains mandatory: genuine owner-signed upgrade preserving data, wrong signer, wrong package, downgrade, corrupt APK, download cancellation, offline feed, rotation and enlarged font. The current public Debug APK is not a production signing identity. Never replace a legitimate certificate or enable the feed to point at a Debug APK.
