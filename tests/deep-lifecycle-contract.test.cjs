'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=path=>fs.readFileSync(path,'utf8');
const service=read('app/src/main/java/es/cinemazero/ShareService.java');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const remote=read('remote/watch/viewer.js');
const broker=read('remote/broker.mjs');
assert(read('remote/server.mjs').includes("from './broker.mjs'"));
assert(read('remote/cloudflare/worker.mjs').includes("from '../broker.mjs'"));
const flow=read('.github/workflows/apk.yml');

// Foreground room recovery is sticky even after choosing TV, stopping only
// LIVE, and enabling or stopping the optional remote bridge.
assert.match(service,/private int roomRestartPolicy\(\)/);
assert.match(service,/getBoolean\("resumeRoom",false\)\?\s*START_STICKY:START_NOT_STICKY/);
const branch=service.slice(service.indexOf('if(ACTION_TV_DISCOVERY.equals(action))'),
  service.indexOf('final boolean recovering=ACTION_RECOVER.equals(action)'));
assert.match(branch,/ACTION_TV_DISCOVERY[\s\S]*?return roomRestartPolicy\(\)/);
assert.match(branch,/ACTION_LIVE_STOP[\s\S]*?return roomRestartPolicy\(\)/);
assert.match(branch,/ACTION_REMOTE_STOP[\s\S]*?return roomRestartPolicy\(\)/);
assert.match(branch,/ACTION_REMOTE_START[\s\S]*?return roomRestartPolicy\(\)/);
assert.match(branch,/ACTION_LIVE_START[\s\S]*?return roomRestartPolicy\(\)/);
assert.match(service,/if \(ACTION_STOP.equals\(action\)\)[\s\S]*?return START_NOT_STICKY/);

// Restored Activity UI must not duplicate the user's imported video or re-run
// a previously handled ACTION_SEND / ACTION_VIEW after orientation changes.
assert.match(main,/if\(savedInstanceState!=null\)restoreDraftState\(savedInstanceState\)/);
assert.match(main,/if\(savedInstanceState==null\)acceptSharedYouTube\(getIntent\(\)\)/);
assert.match(main,/void restoreDraftState\(Bundle saved\)/);
assert.match(main,/candidate\.getParentFile\(\)\.equals\(/);
assert.match(main,/candidate\.getName\(\)\.startsWith\("cinema-video-"\)/);
assert.match(main,/putString\("draftUrl"/);
assert.match(main,/putString\("draftRoomName"/);
assert.match(main,/putString\("draftLocalPath"/);
assert.match(main,/putBoolean\("selectedLiveMic"/);
assert.match(main,/putBoolean\("selectedLiveInternal"/);

// Remote failed network responses must not erase a once-authorized tab PIN.
// Back-to-back refreshes reclaim only the previous cryptographic peer token.
assert.match(remote,/const auth=options\.authToken===undefined\?viewerToken:options\.authToken/);
assert.match(remote,/const epoch=connectionEpoch,connection=peer,token=viewerToken/);
assert.match(remote,/const current=\(\)=>epoch===connectionEpoch&&peer===connection&&!closed/);
assert.match(remote,/body:\{pin,resumeToken:storedPeerToken\(\)\}/);
assert.match(remote,/const invalidPin=!credentialsAccepted&&e\.status===403/);
assert.match(remote,/if\(invalidPin\|\|roomGone\)clearTabPin\(\)/);
assert.match(remote,/if\(suppressAutoResume\|\|tabPin\(\)!==pin\)return/);
assert.match(remote,/if\(forget\)\{suppressAutoResume=true;clearTabPin\(\);soundRequested=false;soundAuthorizedInTab=false;\}/);
assert.match(broker,/const previous=typeof b\.resumeToken==='string'/);
assert.match(broker,/if\(previous\)releasePeer\(r,previous\)/);
assert.match(broker,/join-invalid/);
assert.match(flow,/node quality\/verify\.cjs --candidate/);
const contracts=read('quality/contracts.json');
assert.match(contracts,/remote\/test\/viewer-resilience\.test\.mjs/);
assert.match(contracts,/tests\/deep-lifecycle-contract\.test\.cjs/);
assert(require('../quality/version.cjs').readVersion(read('app/build.gradle')).code>0);
console.log('PASS deep lifecycle: sticky background service, one-time imports, remote stale-packet guards');
