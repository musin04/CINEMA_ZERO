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
const secondaryJob=acceptance.split('  deployed-broker:')[1].split('\n  turn-relay:')[0];
assert.match(secondaryJob,/github\.event_name == 'workflow_dispatch' && inputs\.verify_legacy_railway/,'legacy provider must be an explicit manual check');
assert.match(acceptance,/verify_legacy_railway:[\s\S]*?type: boolean\s+default: false/);
assert(acceptance.includes('branches: [main, feat/cinema-pro-ecosystem-20261128]'),'extended security gates must run on candidate PRs');
for(const job of ['dependency-audit','container-smoke','git-history-secrets','turn-relay'])
 assert(acceptance.includes('  '+job+':'),'missing candidate security job '+job);
assert(acceptance.includes('contents: read')&&!acceptance.includes('contents: write'),'security workflow must stay read-only');

const workerConfig=JSON.parse(fs.readFileSync('remote/cloudflare/wrangler.jsonc','utf8'));
const productionOrigin='https://cinema-cloud-zero.pruebafera1.workers.dev';
assert.equal(workerConfig.vars.PUBLIC_ORIGIN,productionOrigin,'Wrangler production origin must match the approved public Worker');
assert.equal(workerConfig.vars.CZ_RELAY_MODE,'zero-cost','production managed TURN must remain opt-in');
assert(!Object.hasOwn(workerConfig.env.staging.vars,'PUBLIC_ORIGIN'),'staging must not inherit production origin');
for(const vars of [workerConfig.vars,workerConfig.env.staging.vars])
 for(const secret of ['CZ_STATE_SECRET','CZ_ENROLLMENT_KEY','CZ_MIGRATION_KEY','CF_TURN_API_TOKEN'])
  assert(!Object.hasOwn(vars,secret),'runtime secret must stay outside Wrangler source: '+secret);
const gradle=fs.readFileSync('app/build.gradle','utf8');
assert(gradle.includes("providers.gradleProperty('cinemaPublicOrigin')")&&gradle.includes(".orElse('"+productionOrigin+"')"),'Android default and Worker public origin must match; keep explicit overrides');
const cloudWorkflow=fs.readFileSync('.github/workflows/cloud-zero.yml','utf8');
assert(cloudWorkflow.includes('inputs.production_commit')&&cloudWorkflow.includes('node quality/remote-deployment.mjs '+productionOrigin+' "$EXPECTED_COMMIT" off'),'strict read-only production check required');
console.log('PASS production origin, staging isolation, zero-cost mode, external secrets and explicit deployment verification');
