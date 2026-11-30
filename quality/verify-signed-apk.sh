#!/usr/bin/env bash
# Verify one signed release against an independently supplied signer identity.
# Only the certificate fingerprint is emitted; no credentials or APK are copied.
set -euo pipefail
apk="${1:?APK required}"
expected="$(printf '%s' "${2:?signer required}" | tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]')"
code="${3:?version code required}"
version="${4:?version name required}"
[[ "$expected" =~ ^[0-9a-f]{64}$ && "$code" =~ ^[1-9][0-9]*$ && "$version" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]
tools="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/build-tools/36.0.0"
test -s "$apk"
certs="$("$tools/apksigner" verify --min-sdk-version 26 --verbose --print-certs "$apk")"
grep -Fx 'Verified using v2 scheme (APK Signature Scheme v2): true' <<<"$certs" >/dev/null
actual="$(sed -nE 's/^Signer #[0-9]+ certificate SHA-256 digest: ([0-9a-fA-F:]+)$/\1/p' <<<"$certs" | tr -d ':' | tr '[:upper:]' '[:lower:]')"
if [[ "$actual" != "$expected" || ! "$actual" =~ ^[0-9a-f]{64}$ ]]; then
 echo "::error::APK signer does not match the authorized certificate" >&2
 exit 1
fi
badging="$("$tools/aapt" dump badging "$apk")"
grep -F "package: name='es.cinemazero' versionCode='$code' versionName='$version'" <<<"$badging" >/dev/null
if grep -q '^application-debuggable' <<<"$badging"; then
 echo "::error::Refusing a debuggable production APK" >&2
 exit 1
fi
entries="$(unzip -Z -1 "$apk")"
grep -Fx assets/hls.min.js <<<"$entries" >/dev/null
grep -Fx assets/dash.min.js <<<"$entries" >/dev/null
printf '%s\n' "$actual"
