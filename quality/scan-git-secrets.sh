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
node - "$dir/report.json" "$rc" <<'NODE'
const fs=require('node:fs');
const filename=process.argv[2],exit=Number(process.argv[3]);
const report=JSON.parse(fs.readFileSync(filename,'utf8'));
if(!Array.isArray(report))throw Error('Missing or invalid secret scan report');
console.log('Reachable Git history: '+report.length+' potential credential findings (raw values withheld).');
// Only coordinates: no Match, Secret, entropy, commit message or author.
// Restrict paths to ordinary source/config locations before displaying them.
for(const finding of report){
 const file=typeof finding.File==='string'&&/^[A-Za-z0-9_./-]{1,220}$/.test(finding.File)&&!finding.File.split('/').some(s=>/[A-Za-z0-9_-]{48,}/.test(s))?finding.File:'[path withheld]';
 const rule=typeof finding.RuleID==='string'&&/^[a-z0-9_-]{1,80}$/.test(finding.RuleID)?finding.RuleID:'unknown';
 const commit=typeof finding.Commit==='string'&&/^[a-f0-9]{40}$/.test(finding.Commit)?finding.Commit:'unknown';
 const line=Number.isSafeInteger(finding.StartLine)&&finding.StartLine>0?finding.StartLine:null;
 console.log('CREDENTIAL_LOCATION '+JSON.stringify({rule,commit,file,line}));
}
if(report.length||exit===17){console.error('Review and rotate any genuine exposed credentials; do not publish a new beta until resolved.');process.exitCode=1;}
NODE
