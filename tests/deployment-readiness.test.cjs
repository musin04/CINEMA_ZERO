'use strict';
const fs=require('node:fs'),assert=require('node:assert/strict');
const compose=fs.readFileSync('remote/compose.yaml','utf8');
const server=fs.readFileSync('remote/server.mjs','utf8');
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
