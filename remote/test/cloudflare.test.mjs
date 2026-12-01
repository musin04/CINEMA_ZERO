import assert from 'node:assert/strict';
const realFetch=globalThis.fetch;
let issued=0,providerDown=false,credentialGate=null,revokeFailuresRemaining=0;
const revoked=[];
const turnUrls=[
  'turn:turn.cloudflare.com:3478?transport=udp',
  'turn:turn.cloudflare.com:3478?transport=tcp',
  'turns:turn.cloudflare.com:443?transport=tcp',
  'turn:turn.cloudflare.com:53?transport=udp',
  'turn:evil.invalid:3478?transport=udp'
];
globalThis.fetch=async(url,options={})=>{
  if(String(url).startsWith('https://rtc.live.cloudflare.com/')){
    assert.equal(options.headers.Authorization,'Bearer '+process.env.CF_TURN_API_TOKEN);
    if(String(url).endsWith('/revoke')){
      assert.equal(options.method,'POST');revoked.push(String(url));
      if(revokeFailuresRemaining>0){revokeFailuresRemaining--;return new Response('temporary failure',{status:503});}
      return new Response(null,{status:204});
    }
    assert.equal(JSON.parse(options.body).ttl,14400);
    const requestNumber=++issued;
    if(credentialGate)await credentialGate;
    if(providerDown)return new Response('down',{status:503});
    return new Response(JSON.stringify({iceServers:[
      {urls:['stun:stun.cloudflare.com:3478','stun:stun.cloudflare.com:53']},
      {urls:turnUrls,username:'abcdef0123456789'+String(requestNumber).padStart(2,'0'),credential:'fixture-'.repeat(4)}
    ]}),{status:201,headers:{'Content-Type':'application/json'}});
  }
  return realFetch(url,options);
};
process.env.PORT='0';
Object.assign(process.env,{CZ_STATE_FILE:':memory:',CZ_RELAY_MODE:'managed',CZ_RELAY_REQUIRED:'1',CZ_TURN_TTL_SECONDS:'14400',
  CZ_RELAY_GRANTS_PER_DAY:'100',CZ_RELAY_SESSION_GRANTS:'50',CZ_RELAY_BUDGET_BYTES:'100000',CZ_RELAY_GRANT_BYTES:'100'});
process.env.PUBLIC_ORIGIN='https://cinema.test.example';
process.env.CZ_ENROLLMENT_KEY='c'.repeat(64);
process.env.CF_TURN_KEY_ID='key_test_0001';
process.env.CF_TURN_API_TOKEN='t'.repeat(40);
delete process.env.TURN_AUTH_SECRET;
delete process.env.TURN_URLS;
delete process.env.TRUST_PROXY_CLIENT_IP;
const {server}=await import('../server.mjs');
if(!server.listening)await new Promise(resolve=>server.once('listening',resolve));
const base='http://127.0.0.1:'+server.address().port;
async function call(method,path,token,body,headers={}){
  const result=await realFetch(base+path,{
    method,
    headers:{...headers,...(token?{Authorization:'Bearer '+token}:{}),
      ...(body?{'Content-Type':'application/json'}:{})},
    body:body?JSON.stringify(body):undefined
  });
  return {status:result.status,data:await result.json()};
}
try{
  assert.equal((await call('GET','/health')).data.turnConfigured,true);
  const made=await call('POST','/api/rooms',process.env.CZ_ENROLLMENT_KEY,{});
  assert.equal(made.status,201);
  const prefix='/api/rooms/'+made.data.room;
  assert.equal((await call('GET',prefix+'/host/turn','bad')).status,403);
  const host=await call('GET',prefix+'/host/turn',made.data.ownerToken);
  assert.equal(host.status,200);
  assert.equal(host.data.turnConfigured,true);
  assert(host.data.iceServers.some(s=>s.urls.includes('turns:turn.cloudflare.com:443?transport=tcp')));
  assert(!host.data.iceServers.some(s=>s.urls.some(u=>u.includes(':53')||u.includes('evil'))));
  assert(!JSON.stringify(host.data).includes(process.env.CF_TURN_API_TOKEN),'provider key leaked');
  const hostAgain=await call('GET',prefix+'/host/turn',made.data.ownerToken);
  assert.deepEqual(hostAgain.data.iceServers,host.data.iceServers,
    'host TURN credentials changed on repeated request');
  assert.equal(issued,1,'duplicate host TURN credentials unnecessarily issued');
  const joined=await call('POST',prefix+'/join',null,{pin:made.data.pin});
  assert.equal(joined.status,200);
  assert(joined.data.iceServers.some(s=>typeof s.username==='string'&&s.username.startsWith('abcdef0123456789')));
  assert(issued===2,'one unique TURN credential generation per host and viewer');
  const poll=await call('GET',prefix+'/guest/poll',joined.data.token);
  assert.equal(poll.status,200);
  providerDown=true;
  const unavailable=await call('POST',prefix+'/join',null,{pin:made.data.pin});
  assert.equal(unavailable.status,503,'must not issue unusable TURN-less sessions');
  const failedResume=await call('POST',prefix+'/join',null,
    {pin:made.data.pin,resumeToken:joined.data.token});
  assert.equal(failedResume.status,503,'provider failure must not invalidate a live session');
  assert.equal((await call('GET',prefix+'/guest/poll',joined.data.token)).status,200);
  assert.equal(revoked.length,0,'failed replacement revoked the original TURN credential');
  const events=await call('GET',prefix+'/host/events?since=0',made.data.ownerToken);
  assert.deepEqual(events.data.peers,[joined.data.peerId],'failed TURN must not consume a slot');
  // The socket IP, not a forged forwarding header, must determine throttling by default.
  for(let i=0;i<6;i++){
    await call('POST',prefix+'/join',null,{pin:'000bad'},
      {'X-Forwarded-For':'198.51.100.'+(i+1)});
  }
  const blocked=await call('POST',prefix+'/join',null,{pin:'000bad'},
    {'X-Forwarded-For':'198.51.100.240'});
  assert.equal(blocked.status,429,'spoofed XFF bypassed PIN rate limit');
  assert.equal((await call('POST',prefix+'/guest/leave',joined.data.token,{})).status,200);
  assert.equal(revoked.length,1,'exiting guest TURN token not revoked');
  assert.equal((await call('DELETE',prefix+'/host',made.data.ownerToken)).status,200);
  assert.equal(revoked.length,2,'host TURN token not revoked on room close');

  // Race regression: four pending TURN requests must reserve all four slots.
  // A fifth join is rejected even before the provider resolves its promises.
  providerDown=false;
  const concurrentRoom=await call('POST','/api/rooms',process.env.CZ_ENROLLMENT_KEY,{});
  assert.equal(concurrentRoom.status,201);
  const concurrentPrefix='/api/rooms/'+concurrentRoom.data.room;
  let releaseGate;
  credentialGate=new Promise(resolve=>{releaseGate=resolve;});
  const priorIssued=issued;
  const simultaneous=Array.from({length:4},()=>call('POST',concurrentPrefix+'/join',null,
    {pin:concurrentRoom.data.pin}));
  try{
    for(let retry=0;retry<100&&issued<priorIssued+4;retry++)
      await new Promise(resolve=>setTimeout(resolve,10));
    assert.equal(issued,priorIssued+4,'not all four concurrent joins reached TURN');
    const overflow=await call('POST',concurrentPrefix+'/join',null,{pin:concurrentRoom.data.pin});
    assert.equal(overflow.status,409,'fifth join bypassed four-slot reservation');
    assert.equal(issued,priorIssued+4,'overflow join consumed TURN credentials');
  }finally{
    credentialGate=null;releaseGate();
  }
  const established=await Promise.all(simultaneous);
  assert(established.every(entry=>entry.status===200),'reserved joins failed');
  const concurrentEvents=await call('GET',concurrentPrefix+'/host/events?since=0',
    concurrentRoom.data.ownerToken);
  assert.equal(concurrentEvents.data.peers.length,4,'room exceeded capacity');
  const old=established[0].data;
  credentialGate=new Promise(resolve=>{releaseGate=resolve;});
  const replacementIssued=issued;
  const replaceFirst=call('POST',concurrentPrefix+'/join',null,
    {pin:concurrentRoom.data.pin,resumeToken:old.token});
  try{
    for(let retry=0;retry<100&&issued===replacementIssued;retry++)
      await new Promise(resolve=>setTimeout(resolve,10));
    assert.equal(issued,replacementIssued+1,'replacement did not reach provider');
    assert.equal((await call('GET',concurrentPrefix+'/guest/poll',old.token)).status,200,
      'pending replacement must preserve current session');
    assert.equal((await call('POST',concurrentPrefix+'/join',null,
      {pin:concurrentRoom.data.pin,resumeToken:old.token})).status,409,
      'duplicate replacement consumed another slot');
    assert.equal((await call('POST',concurrentPrefix+'/join',null,
      {pin:concurrentRoom.data.pin})).status,409,'replacement freed a slot too early');
    assert.equal(issued,replacementIssued+1,'rejected joins must not mint credentials');
  }finally{credentialGate=null;releaseGate();}
  const replaced=await replaceFirst;
  assert.equal(replaced.status,200);
  assert.equal((await call('GET',concurrentPrefix+'/guest/poll',old.token)).status,403);
  assert.equal((await call('GET',concurrentPrefix+'/guest/poll',replaced.data.token)).status,200);
  const afterReplacement=await call('GET',concurrentPrefix+'/host/events?since=0',concurrentRoom.data.ownerToken);
  assert.equal(afterReplacement.data.peers.length,4);
  assert(!afterReplacement.data.peers.includes(old.peerId));
  assert(afterReplacement.data.peers.includes(replaced.data.peerId));
  assert.equal((await call('DELETE',concurrentPrefix+'/host',
    concurrentRoom.data.ownerToken)).status,200);

  // Provider HTTP failure (not just network rejection) is retried and counted.
  const retryRoom=await call('POST','/api/rooms',process.env.CZ_ENROLLMENT_KEY,{});
  assert.equal(retryRoom.status,201);
  const retryPrefix='/api/rooms/'+retryRoom.data.room;
  const retryGuest=await call('POST',retryPrefix+'/join',null,{pin:retryRoom.data.pin});
  assert.equal(retryGuest.status,200);
  const previousRevocations=revoked.length;
  revokeFailuresRemaining=1;
  assert.equal((await call('POST',retryPrefix+'/guest/leave',retryGuest.data.token,{})).status,200);
  assert.equal(revoked.length,previousRevocations+1);
  for(let i=0;i<100&&revoked.length<previousRevocations+2;i++)await new Promise(resolve=>setTimeout(resolve,25));
  assert.equal(revoked.length,previousRevocations+2,'failed revocation must retry');
  assert.equal(revoked.at(-1),revoked.at(-2),'retry must target the same retired credential');
  const metrics=await call('GET','/api/admin/metrics',process.env.CZ_ENROLLMENT_KEY);
  assert(metrics.data.counters.turnRevokeFailures>=1);
  assert.equal(metrics.data.counters.turnRevokeExhausted,0);
  assert.equal((await call('DELETE',retryPrefix+'/host',retryRoom.data.ownerToken)).status,200);
  console.log('PASS Cloudflare TURN caching, atomic joins, permissions, revocation and safe rate limits');
}finally{
  globalThis.fetch=realFetch;
  await new Promise(resolve=>server.close(resolve));
}
