import assert from 'node:assert/strict';
const realFetch=globalThis.fetch;
let issued=0,providerDown=false;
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
      return new Response(null,{status:204});
    }
    assert.equal(JSON.parse(options.body).ttl,14400);
    issued++;
    if(providerDown)return new Response('down',{status:503});
    return new Response(JSON.stringify({iceServers:[
      {urls:['stun:stun.cloudflare.com:3478','stun:stun.cloudflare.com:53']},
      {urls:turnUrls,username:'abcdef0123456789'+String(issued).padStart(2,'0'),credential:'fedcba9876543210'}
    ]}),{status:201,headers:{'Content-Type':'application/json'}});
  }
  return realFetch(url,options);
};
process.env.PORT='0';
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
  const joined=await call('POST',prefix+'/join',null,{pin:made.data.pin});
  assert.equal(joined.status,200);
  assert(joined.data.iceServers.some(s=>typeof s.username==='string'&&s.username.startsWith('abcdef0123456789')));
  assert(issued===2,'one unique TURN credential generation per host and viewer');
  const poll=await call('GET',prefix+'/guest/poll',joined.data.token);
  assert.equal(poll.status,200);
  providerDown=true;
  const unavailable=await call('POST',prefix+'/join',null,{pin:made.data.pin});
  assert.equal(unavailable.status,503,'must not issue unusable TURN-less sessions');
  const events=await call('GET',prefix+'/host/events?since=0',made.data.ownerToken);
  assert.deepEqual(events.data.peers,[joined.data.peerId],'failed TURN must not consume a slot');
  // The socket IP, not a forged forwarding header, must determine throttling by default.
  for(let i=0;i<4;i++){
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
  console.log('PASS Cloudflare TURN provider, private secrets, fail closed, spoof-resistant IP limit');
}finally{
  globalThis.fetch=realFetch;
  await new Promise(resolve=>server.close(resolve));
}
