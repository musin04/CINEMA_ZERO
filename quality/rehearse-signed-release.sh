#!/usr/bin/env bash
# PR-only rehearsal: keys are randomly generated on the runner, never uploaded.
set -euo pipefail
unsigned="${1:?unsigned APK required}"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
umask 077
export CINEMA_TEST_KEY_PASSWORD="$(openssl rand -hex 24)"
tools="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}/build-tools/36.0.0"
code="$(node quality/version.cjs code)"
version="$(node quality/version.cjs name)"
for key in a b; do
 keytool -genkeypair -alias rehearsal -keyalg RSA -keysize 2048 -validity 2 \
   -dname "CN=Cinema CI ephemeral $key" -storetype PKCS12 -keystore "$work/$key.p12" \
   -storepass:env CINEMA_TEST_KEY_PASSWORD -keypass:env CINEMA_TEST_KEY_PASSWORD -noprompt >/dev/null 2>&1
 keytool -exportcert -alias rehearsal -keystore "$work/$key.p12" \
   -storepass:env CINEMA_TEST_KEY_PASSWORD -file "$work/$key.der" >/dev/null 2>&1
 "$tools/apksigner" sign --ks "$work/$key.p12" --ks-key-alias rehearsal \
   --ks-pass env:CINEMA_TEST_KEY_PASSWORD --key-pass env:CINEMA_TEST_KEY_PASSWORD \
   --v1-signing-enabled true --v2-signing-enabled true --out "$work/$key.apk" "$unsigned"
done
expected="$(sha256sum "$work/a.der" | cut -d' ' -f1)"
other="$(sha256sum "$work/b.der" | cut -d' ' -f1)"
test "$expected" != "$other"
bash quality/verify-signed-apk.sh "$work/a.apk" "$expected" "$code" "$version" >/dev/null
bash quality/verify-signed-apk.sh "$work/b.apk" "$other" "$code" "$version" >/dev/null
if bash quality/verify-signed-apk.sh "$work/b.apk" "$expected" "$code" "$version"; then
 echo "Wrong signer accepted" >&2; exit 1
fi
if bash quality/verify-signed-apk.sh "$work/a.apk" "$expected" "$((code+1))" "$version"; then
 echo "Wrong version accepted" >&2; exit 1
fi
cp "$work/a.apk" "$work/tampered.apk"
python3 - "$work/tampered.apk" <<'PY'
import sys, zipfile, struct
name=sys.argv[1]
with zipfile.ZipFile(name) as z:
    offset=z.getinfo("assets/hls.min.js").header_offset
with open(name,"r+b") as f:
    f.seek(offset+26)
    filename, extra=struct.unpack("<HH",f.read(4))
    f.seek(offset+30+filename+extra)
    position=f.tell()
    byte=f.read(1)
    assert byte
    f.seek(position)
    f.write(bytes([byte[0]^1]))
PY
if "$tools/apksigner" verify --min-sdk-version 26 "$work/tampered.apk" >/dev/null 2>&1; then
 echo "Tampered signature accepted" >&2; exit 1
fi
echo 'PASS signed Release rehearsal: two real signatures, correct package/version, wrong signer/version and tampered APK rejected; no production key or APK published'
# Optional second input is a locally built older-version fixture on an isolated emulator.
if [ "$#" -eq 2 ]; then
 previous="$2"
 adb="${ADB:?isolated emulator ADB required}"
 "$tools/apksigner" sign --ks "$work/a.p12" --ks-key-alias rehearsal \
   --ks-pass env:CINEMA_TEST_KEY_PASSWORD --key-pass env:CINEMA_TEST_KEY_PASSWORD \
   --v1-signing-enabled true --v2-signing-enabled true --out "$work/previous.apk" "$previous"
 bash quality/verify-signed-apk.sh "$work/previous.apk" "$expected" "$((code-1))" '0.0.0' >/dev/null
 # Debug instrumentation ran first. All package/data operations are on the CI AVD only.
 package_installed(){
   "$adb" shell pm path es.cinemazero | tr -d '\r' | grep -q '^package:'
 }
 # AGP may already have removed the instrumented package. Only uninstall if
 # present; if uninstall fails and the package still exists, fail closed.
 if package_installed; then
   "$adb" uninstall es.cinemazero || { if package_installed; then exit 1; fi; }
 fi
 if package_installed; then echo 'Debug package still present' >&2; exit 1; fi
 "$adb" install "$work/previous.apk"
 installed_code(){
   "$adb" shell dumpsys package es.cinemazero | tr -d '\r' | sed -nE 's/^[[:space:]]*versionCode=([0-9]+).*/\1/p' | head -n 1
 }
 test "$(installed_code)" = "$((code-1))"
 "$adb" install -r "$work/a.apk"
 test "$(installed_code)" = "$code"
 expect_reject(){
   local apk="$1" reason="$2" output
   if output="$("$adb" install -r "$apk" 2>&1)"; then
     echo "Unexpected Android package installation success" >&2; exit 1
   fi
   grep -F "$reason" <<<"$output" >/dev/null || { printf '%s\n' "$output" >&2; exit 1; }
   test "$(installed_code)" = "$code"
 }
 expect_reject "$work/b.apk" INSTALL_FAILED_UPDATE_INCOMPATIBLE
 expect_reject "$work/previous.apk" INSTALL_FAILED_VERSION_DOWNGRADE
 "$adb" shell am start -W -n es.cinemazero/.MainActivity
 "$adb" shell pidof es.cinemazero >/dev/null
 "$adb" uninstall es.cinemazero
 echo 'PASS Android emulator: install old signed Release, upgrade to current signer, reject wrong signer and downgrade, start updated app'
fi
