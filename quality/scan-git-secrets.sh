#!/usr/bin/env bash
# Read-only audit of all reachable fetched Git refs. Never print raw matches.
set -euo pipefail
test "$(git rev-parse --is-shallow-repository)" = false
dir="$(mktemp -d)"
chmod 700 "$dir"
trap 'rm -rf "$dir"' EXIT
umask 077
curl --fail --silent --show-error --location --retry 2 --max-time 90 \
  'https://github.com/gitleaks/gitleaks/releases/download/v8.30.1/gitleaks_8.30.1_linux_x64.tar.gz' -o "$dir/gitleaks.tar.gz"
echo "551f6fc83ea457d62a0d98237cbad105af8d557003051f41f3e7ca7b3f2470eb  $dir/gitleaks.tar.gz" | sha256sum --check --status
tar -xzf "$dir/gitleaks.tar.gz" -C "$dir" gitleaks
set +e
"$dir/gitleaks" git --log-opts='--all --full-history' --redact=100 --no-banner \
  --report-format json --report-path "$dir/report.json" --exit-code 17 . > "$dir/scan.log" 2>&1
rc=$?
set -e
if [ "$rc" -ne 0 ] && [ "$rc" -ne 17 ]; then
  echo 'Git history scan failed to complete; no clean result claimed.' >&2
  exit "$rc"
fi
node quality/git-secret-policy.cjs "$dir/report.json" "$rc"
