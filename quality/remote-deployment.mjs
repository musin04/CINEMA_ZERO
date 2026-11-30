import assert from 'node:assert/strict';
import {pathToFileURL} from 'node:url';
export async function checkDeployment({origin,commit,expectedTurn,expectedStable=false,local=false}){
 const parsed=new URL(origin);
 assert.equal(parsed.origin,origin,'Use an exact origin without path or credentials');
 assert(!parsed.username&&!parsed.password&&(!parsed.hash)&&(!parsed.search),'Invalid origin');
 assert(parsed.protocol==='https:'||(local&&parsed.protocol==='http:'&&['127.0.0.1','[::1]','localhost'].includes(parsed.hostname)),'HTTPS required except explicit loopback test');
 assert(/^[a-f0-9]{40}$/.test(commit),'Full expected commit SHA required');
 assert(typeof expectedTurn==='boolean'&&typeof expectedStable==='boolean','Explicit expected TURN and stable status required');
 const get=(route,options={})=>fetch(origin+route,{...options,redirect:'error',cache:'no-store',signal:AbortSignal.timeout(8000)});
 const health=await get('/health');assert.equal(health.status,200,'Health endpoint unavailable');
 const state=await health.json();
 assert(state.ok===true&&state.service==='cinema-zero-signal'&&state.protocolRevision===2,'Incorrect service or protocol revision');
 assert.equal(state.commit,commit,'Deployment commit differs from reviewed candidate');
 assert.equal(state.turnConfigured,expectedTurn,'Unexpected TURN configuration');
 assert.equal(state.stableUpdateAvailable,expectedStable,'Unexpected stable update availability');
 if(!local){const sameOrigin=await get('/health',{headers:{Origin:origin}});assert.equal(sameOrigin.status,200,'Configured public origin does not match deployed endpoint');}
 const update=await get('/api/update/android');assert.equal(update.status,200);
 const feed=await update.json();assert.equal(feed.available,expectedStable,'Unexpected stable update feed');
 if(!expectedStable)assert.deepEqual(feed,{available:false},'Inactive update channel must disclose no release data');
 const viewer=await get('/watch/'+'0'.repeat(40));assert.equal(viewer.status,200);
 assert.match(viewer.headers.get('content-security-policy')||'',/frame-ancestors 'none'/);
 assert.equal(viewer.headers.get('x-content-type-options'),'nosniff');
 assert.match(await viewer.text(),/id="remoteFullChat"/);
 const script=await get('/watch/viewer.js');assert.equal(script.status,200);
 assert.match(script.headers.get('content-type')||'',/javascript/);assert.match(await script.text(),/function exportLiveMetrics/);
 const unauthorized=await get('/api/rooms',{method:'POST',headers:{'Content-Type':'application/json'},body:'{}'});
 assert.equal(unauthorized.status,403,'Anonymous room creation not denied');
 const crossOrigin=await get('/health',{headers:{Origin:'https://invalid-origin.example'}});
 assert.equal(crossOrigin.status,403,'Foreign origin not denied');
 return {commit,protocolRevision:2,turnConfigured:expectedTurn,stableUpdateAvailable:expectedStable,health:true,viewer:true,anonymousDenied:true,foreignOriginDenied:true,publicOriginVerified:!local,physicalRelayVerified:false};
}
if(process.argv[1]&&import.meta.url===pathToFileURL(process.argv[1]).href){
 const [origin,commit,turn,...flags]=process.argv.slice(2);
 try{
  assert(['on','off'].includes(turn),'Usage: node quality/remote-deployment.mjs ORIGIN COMMIT on|off [--local] [--stable]');
  const result=await checkDeployment({origin,commit,expectedTurn:turn==='on',expectedStable:flags.includes('--stable'),local:flags.includes('--local')});
  console.log(JSON.stringify(result,null,2));
 }catch(e){console.error('Deployment verification failed: '+e.message);process.exitCode=1;}
}
