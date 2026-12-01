'use strict';
const fs=require('node:fs'),assert=require('node:assert/strict');
const compose=fs.readFileSync('remote/compose.yaml','utf8');
const server=['server.mjs','broker.mjs','room-storage.mjs'].map(file=>fs.readFileSync('remote/'+file,'utf8')).join('\n');
for(const match of server.matchAll(/from '\.\/([^']+)'/g)){
 const file=match[1];assert(fs.existsSync('remote/'+file),'missing server module '+file);
 assert(compose.includes('./'+file+':/app/'+file+':ro'),'Compose missing server module '+file);
}
assert(compose.includes('./watch:/app/watch:ro'));
assert(server.includes('protocolRevision:2')&&server.includes('stableUpdateAvailable:updateManifest.available===true'));
console.log('PASS deployment module inventory and explicit health protocol');

const docker=fs.readFileSync('remote/Dockerfile','utf8');
assert(docker.includes('USER node')&&docker.includes('server.mjs update-manifest.mjs')&&docker.includes('COPY --chown=node:node watch/'));
for(const match of server.matchAll(/from '\.\/([^']+)'/g)){
 const file=match[1];assert(docker.split('\n').some(line=>line.startsWith('COPY --chown=node:node ')&&line.split(/ +/).includes(file)),'Docker image missing server module '+file);
}
assert(!docker.includes('COPY . ')&&!docker.includes('CZ_ENROLLMENT_KEY'));
assert(fs.readFileSync('remote/.dockerignore','utf8').includes('.env'));

const acceptance=fs.readFileSync('.github/workflows/acceptance.yml','utf8');
assert(acceptance.includes('branches: [main, feat/cinema-pro-ecosystem-20261128]'),'extended security gates must run on candidate PRs');
for(const job of ['dependency-audit','container-smoke','git-history-secrets','turn-relay'])
 assert(acceptance.includes('  '+job+':'),'missing candidate security job '+job);
assert(acceptance.includes('contents: read')&&!acceptance.includes('contents: write'),'security workflow must stay read-only');
