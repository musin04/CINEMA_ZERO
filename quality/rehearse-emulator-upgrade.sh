#!/usr/bin/env bash
# Executed only after instrumentation on the isolated CI emulator.
# Both APKs are built from this candidate; the old code is a synthetic fixture,
# not a historical release. Never use a real owner key or a user device.
set -euo pipefail
test -n "${CI:-}"
test -n "${ADB:-}"
serial="$("$ADB" get-serialno)"
[[ "$serial" =~ ^emulator-[0-9]+$ ]]
work="$(mktemp -d)"
cp app/build.gradle "$work/build.gradle.original"
restore(){
 cp "$work/build.gradle.original" app/build.gradle
 rm -rf "$work"
}
trap restore EXIT
vendor="$work/vendor"
npm install --prefix "$vendor" --no-audit --no-fund --no-save --ignore-scripts hls.js@1.7.3 dashjs@5.3.0
cp "$vendor/node_modules/hls.js/dist/hls.min.js" app/src/main/assets/hls.min.js
cp "$vendor/node_modules/dashjs/dist/modern/umd/dash.all.min.js" app/src/main/assets/dash.min.js
code="$(node quality/version.cjs code)"
test "$code" -gt 1
./gradlew --no-daemon :app:assembleRelease
cp app/build/outputs/apk/release/app-release-unsigned.apk "$work/current.apk"
python3 - "$((code-1))" <<'PY'
from pathlib import Path
import re,sys
path=Path("app/build.gradle")
text=path.read_text()
text,n=re.subn(r"(?m)^(\s*versionCode\s+)\d+\s*$",lambda m:m.group(1)+sys.argv[1],text)
assert n==1
text,n=re.subn(r"(?m)^(\s*versionName\s+)'[^']+'\s*$",lambda m:m.group(1)+"'0.0.0'",text)
assert n==1
path.write_text(text)
PY
./gradlew --no-daemon :app:assembleRelease
cp app/build/outputs/apk/release/app-release-unsigned.apk "$work/previous.apk"
cp "$work/build.gradle.original" app/build.gradle
git diff --exit-code -- app/build.gradle
bash quality/rehearse-signed-release.sh "$work/current.apk" "$work/previous.apk"
