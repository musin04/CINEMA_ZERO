import assert from 'node:assert/strict';
import crypto from 'node:crypto';
import http from 'node:http';
process.env.PORT='0';
process.env.CZ_STATE_FILE=':memory:';
process.env.CZ_ROOM_IDLE_SECONDS='180';
process.env.RAILWAY_GIT_COMMIT_SHA='e'.repeat(40);
process.env.PUBLIC_ORIGIN='https://cinema.test.example';
process.env.CZ_ENROLLMENT_KEY='a'.repeat(64);
process.env.TURN_AUTH_SECRET='b'.repeat(64);
process.env.TURN_URLS='turn:turn.example.org:3478?transport=udp';
const {server}=await import('../server.mjs');
if(!server.listening)await new Promise(resolve=>server.once('listening',resolve));
const base='http://127.0.0.1:'+server.address().port;
const admin=process.env.CZ_ENROLLMENT_KEY;
let assertions=0;
function check(condition,reason){assert(condition,reason);assertions++;}
async function call(method,path,token,body,origin){
  const response=await fetch(base+path,{
    method,
    headers:{...(token?{Authorization:'Bearer '+token}:{}),
      ...(body?{'Content-Type':'application/json'}:{}),
      ...(origin?{Origin:origin}:{})},
    body:body?JSON.stringify(body):undefined
  });
  const json=await response.text();
  return {status:response.status,data:JSON.parse(json),bytes:Buffer.byteLength(json)};
}
async function raw(path,token,body,contentType='application/json'){
  const response=await fetch(base+path,{method:'POST',headers:{'Content-Type':contentType,...(token?{Authorization:'Bearer '+token}:{})},body});
  return {status:response.status,data:await response.json()};
}
try{
  check((await call('GET','/health')).data.turnConfigured===true,'TURN not configured');
  const health=(await call('GET','/health')).data;
  check(health.protocolRevision===2&&health.stableUpdateAvailable===false,'health distinguishes protocol and inactive update feed');
  const stable=await call('GET','/api/update/android');
  check(stable.status===200&&stable.data.available===false,'unpublished stable update must remain unavailable');
  check((await call('POST','/api/rooms','wrong')).status===403,'room created without secret');
  const created=await call('POST','/api/rooms',admin,{});
  check(created.status===201,'room creation failed');
  const {room,ownerToken,pin,watchUrl}=created.data;
  check(room.length===40&&ownerToken.length===64&&/^\d{6}$/.test(pin),'room secrets malformed');
  check(watchUrl==='https://cinema.test.example/watch/'+room+'#pin='+pin,'PIN URL malformed');
  check((await call('POST','/api/rooms',admin,{},'https://evil.test')).status===403,
    'cross origin mutation accepted');
  const prefix='/api/rooms/'+room;
  check((await call('POST',prefix+'/join',null,{pin:'zzzzzz'})).status===403,
    'invalid guest PIN accepted');
  check((await call('GET',prefix+'/host/events?since=0','bad')).status===403,
    'invalid host token accepted');
  const viewers=[];
  for(let i=0;i<4;i++){
    const joined=await call('POST',prefix+'/join',null,{pin});
    check(joined.status===200,'guest refused');
    viewers.push(joined.data);
  }
  check((await call('POST',prefix+'/join',null,{pin})).status===409,
    'max four guest limit bypassed');
  // Regression 1.7: the broker rejects 33 ICE candidates at once. Android
  // must submit them in <=32 chunks or the queue stalls indefinitely.
  const second=viewers[1];
  check((await call('POST',prefix+'/guest/chat',null,{text:'no'})).status===403,'anonymous remote chat denied');
  check((await call('POST',prefix+'/host/chat',second.token,{text:'no'})).status===403,'guest cannot impersonate host');
  check((await call('POST',prefix+'/guest/chat',second.token,{text:'x'.repeat(161)})).status===400,'chat length bounded');
  check((await call('POST',prefix+'/guest/chat',second.token,{text:'Hola <img onerror=alert(1)>'})).status===200,'authenticated remote chat');
  check((await call('POST',prefix+'/guest/chat',second.token,{text:'spam'})).status===429,'chat sender throttled');
  check((await call('POST',prefix+'/host/chat',ownerToken,{text:'Bienvenido'})).status===200,'authenticated host chat');
  const conversation=(await call('GET',prefix+'/guest/poll',viewers[0].token)).data.chat;
  check(conversation.length===2&&conversation[0].seq===1&&conversation[1].name==='Anfitrión','ordered conversation');
  check(!JSON.stringify(conversation).includes(second.token),'chat never leaks token');
  check((await call('GET',prefix+'/host/events?since=0',ownerToken)).data.chat.length===2,'host can read conversation');
  const hostCurrent=await call('GET',prefix+'/host/events?since=0&chatSince=2',ownerToken);
  check(hostCurrent.status===200&&!Object.hasOwn(hostCurrent.data,'chat'),'host needlessly received the same conversation');
  const missed=await call('GET',prefix+'/guest/poll?chatSince=1',viewers[0].token);
  check(missed.status===200&&missed.data.chat.length===2,'a missed chat revision must recover the bounded history');
  check((await call('GET',prefix+'/guest/poll?chatSince=999',viewers[0].token)).data.chat.length===2,'unknown cursor needs a full snapshot');
  for(const payload of ['null','[]','42','"texto"','{'])check((await raw(prefix+'/host/peer',ownerToken,payload)).status===400,'malformed JSON shape was not rejected');
  check((await raw(prefix+'/host/peer',ownerToken,'{}','application/json-other')).status===415,'invalid MIME accepted');
  check((await call('POST',prefix+'/join',null,{pin:123456})).status===403,'numeric PIN must be rejected cleanly');
  const candidateBatch=Array.from({length:33},(_,i)=>({
    mid:'0',line:0,data:Buffer.from('candidate:'+i+' 1 UDP 123 203.0.113.1 5000 typ srflx').toString('base64')
  }));
  check((await call('POST',prefix+'/host/peer',ownerToken,{
    id:second.peerId,answer:'uncommitted',error:'uncommitted',candidates:[candidateBatch[0],null]})).status===400,'null ICE item was not rejected');
  const untouched=(await call('GET',prefix+'/guest/poll',second.token)).data;
  check(untouched.answer===''&&untouched.error===''&&untouched.candidates.length===0,'invalid batch partially changed peer');
  check((await call('POST',prefix+'/host/peer',ownerToken,{
    id:second.peerId,candidates:candidateBatch})).status===413,
    'broker incorrectly accepted oversize ICE batch');
  check((await call('POST',prefix+'/host/peer',ownerToken,{
    id:second.peerId,candidates:candidateBatch.slice(0,32)})).status===200,
    'first 32-candidate batch rejected');
  check((await call('POST',prefix+'/host/peer',ownerToken,{
    id:second.peerId,candidates:candidateBatch.slice(32)})).status===200,
    'remainder candidate batch rejected');
  const firstBatch=(await call('GET',prefix+'/guest/poll',second.token)).data.candidates;
  check(firstBatch.length===32&&firstBatch[0].seq===1&&firstBatch[31].seq===32,'first ICE batch incomplete');
  // Simulate discarding an HTTP response: retry without ACK must replay it.
  const replay=(await call('GET',prefix+'/guest/poll',second.token)).data.candidates;
  check(JSON.stringify(replay)===JSON.stringify(firstBatch),'unacknowledged ICE batch lost');
  for(const ack of ['33','-1','1.5','999','1&iceAck=2']){
    check((await call('GET',prefix+'/guest/poll?iceAck='+ack,second.token)).status===400,'future/malformed ACK accepted');
  }
  check((await call('POST',prefix+'/host/peer',ownerToken,{id:second.peerId,candidates:candidateBatch.slice(0,32)})).status===200,'idempotent host retry rejected');
  const remainder=(await call('GET',prefix+'/guest/poll?iceAck=32',second.token)).data.candidates;
  check(remainder.length===1&&remainder[0].seq===33,'queued ICE remainder lost');
  check((await call('GET',prefix+'/guest/poll?iceAck=32',second.token)).data.candidates[0].seq===33,'lost ACK response dropped next batch');
  check((await call('GET',prefix+'/guest/poll?iceAck=1',second.token)).data.candidates[0].seq===33,'stale ACK regressed cursor');
  check((await call('GET',prefix+'/guest/poll?iceAck=33',second.token)).data.candidates.length===0,'acknowledged candidates retained');
  check((await call('POST',prefix+'/host/peer',ownerToken,{id:second.peerId,candidates:candidateBatch})).status===413,'oversized replay accepted');
  check((await call('POST',prefix+'/host/peer',ownerToken,{id:second.peerId,candidates:candidateBatch.slice(0,32)})).status===200,'old host retry rejected');
  check((await call('GET',prefix+'/guest/poll',second.token)).data.candidates.length===0,'acknowledged duplicate re-enqueued');
  // Acknowledgements and capacity are scoped to one authenticated peer.
  check((await call('GET',prefix+'/guest/poll?iceAck=33',viewers[2].token)).status===400,'peer acknowledged another peer sequence');
  const extra=Array.from({length:96},(_,i)=>({mid:'0',line:0,data:Buffer.from('candidate:extra'+i+' 1 UDP 123 203.0.113.1 5000 typ host').toString('base64')}));
  for(let offset=0;offset<64;offset+=32)
    check((await call('POST',prefix+'/host/peer',ownerToken,{id:second.peerId,candidates:extra.slice(offset,offset+32)})).status===200,'bounded new host ICE rejected');
  check((await call('POST',prefix+'/host/peer',ownerToken,{id:second.peerId,candidates:extra.slice(64)})).status===429,'overflow silently truncated');
  const afterOverflow=(await call('GET',prefix+'/guest/poll',second.token)).data.candidates;
  check(afterOverflow.length===32&&afterOverflow[0].seq===34&&afterOverflow[31].seq===65,'overflow changed accepted queue');
  const remaining=(await call('GET',prefix+'/guest/poll?iceAck=65',second.token)).data.candidates;
  check(remaining.length===32&&remaining[31].seq===97,'overflow partially committed');
  check((await call('GET',prefix+'/guest/poll?iceAck=97',second.token)).data.candidates.length===0,'overflow added partial candidates');
  const first=viewers[0];
  check(first.iceServers.some(s=>s.urls.some(u=>u.startsWith('turn:'))),'TURN urls not provided');
  const turn=first.iceServers.find(s=>s.username);
  const expected=crypto.createHmac('sha1',process.env.TURN_AUTH_SECRET)
    .update(turn.username).digest('base64');
  check(turn.credential===expected,'coturn time-limited password invalid');
  const validSdp='v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\ns=-\r\nt=0 0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96\r\nc=IN IP4 0.0.0.0\r\na=mid:0\r\na=ice-ufrag:abcd\r\na=ice-pwd:'+('a'.repeat(22))+'\r\na=fingerprint:sha-256 '+Array(32).fill('AA').join(':')+'\r\na=setup:active\r\na=rtpmap:96 VP8/90000\r\n';
  const offer=validSdp.replace('setup:active','setup:actpass');
  for(const sdp of [null,'v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96',offer.replace('a=mid:0','a=mid:'),offer.replace('ice-pwd:','invalid:')]){
    check((await call('POST',prefix+'/guest/offer',first.token,{sdp})).status===400,'malformed guest offer accepted');
  }
  check((await call('POST',prefix+'/guest/offer',first.token,{sdp:offer})).status===200,
    'SDP offer rejected');
  check((await call('POST',prefix+'/guest/offer',first.token,{sdp:offer})).status===200,
    'identical offer retry rejected');
  check((await call('POST',prefix+'/guest/offer',first.token,{sdp:offer.replace('o=- 1 2','o=- 1 3')})).status===409,'conflicting offer accepted');
  const events=await call('GET',prefix+'/host/events?since=0',ownerToken);
  check(events.data.events.length===1&&events.data.events[0].sdp===offer,
    'host did not receive offer');
  const candidate='candidate:1 1 UDP 123 192.168.0.1 5500 typ host';
  check((await call('POST',prefix+'/guest/candidate',first.token,{
    candidate,mid:'0',line:0})).status===200,'guest candidate rejected');
  check((await call('POST',prefix+'/guest/candidate',first.token,{candidate,mid:'0',line:0})).status===200,'guest ICE retry failed');
  for(const invalid of [{candidate,mid:'wrong',line:0},{candidate,mid:'0',line:1},{candidate:'candidate:bad',mid:'0',line:0}]){
    check((await call('POST',prefix+'/guest/candidate',first.token,invalid)).status===400,'invalid guest ICE accepted');
  }
  const ice=await call('GET',prefix+'/host/events?since=1',ownerToken);
  check(ice.data.events.length===1&&ice.data.events[0].candidate===candidate,
    'host ICE bridge broken');
  for(const answer of [null,7,'','v=0','v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96','x'.repeat(14001),validSdp.replace('m=video','m=audio'),validSdp.replace('video 9','video 99999'),validSdp+'a=mid:0\r\n',validSdp.replace('t=0 0','t=invalid'),validSdp.replace('setup:active','setup:actpass'),validSdp.replace('ice-ufrag:abcd','ice-ufrag:a'),validSdp.replace('fingerprint:sha-256','fingerprint:sha-1'),validSdp.replace('SAVPF 96','SAVPF 97')]){
    check((await call('POST',prefix+'/host/peer',ownerToken,{id:first.peerId,answer,error:'must not commit',candidates:[candidateBatch[0]]})).status===400,'invalid answer accepted');
    const unchanged=(await call('GET',prefix+'/guest/poll',first.token)).data;
    check(unchanged.answer===''&&unchanged.error===''&&unchanged.candidates.length===0,'invalid SDP committed partial state');
  }
  check((await call('POST',prefix+'/host/peer',ownerToken,{id:first.peerId,answer:validSdp,candidates:[candidateBatch[0],null]})).status===400,'valid answer with invalid batch accepted');
  check((await call('GET',prefix+'/guest/poll',first.token)).data.answer==='','invalid ICE batch committed answer');
  const hostPayload={id:first.peerId,answer:validSdp,
    candidates:[{mid:'0',line:0,data:Buffer.from(candidate).toString('base64')}]};
  check((await call('POST',prefix+'/host/peer',ownerToken,hostPayload)).status===200,
    'host answer delivery rejected');
  const response=await call('GET',prefix+'/guest/poll',first.token);
  check(response.data.answer===hostPayload.answer&&response.data.candidates.length===1,
    'guest answer or ICE missing');
  check(response.data.candidates[0].seq===1,'first peer sequence must start independently');
  const compact=await call('GET',prefix+'/guest/poll?answerSeen=1&chatSince=2',first.token);
  check(compact.status===200&&!Object.hasOwn(compact.data,'answer')&&!Object.hasOwn(compact.data,'chat'),'confirmed data was retransmitted');
  check(compact.data.candidates[0].seq===1&&compact.data.active,'compact polls still replay unconfirmed ICE');
  check(compact.bytes<response.bytes,'compact polling must save payload bytes');
  console.log('POLL_BODY_BYTES full='+response.bytes+' current='+compact.bytes);
  check((await call('POST',prefix+'/host/peer',ownerToken,hostPayload)).status===200,'identical host answer retry failed');
  check((await call('POST',prefix+'/host/peer',ownerToken,{...hostPayload,answer:validSdp.replace('o=- 1 2','o=- 1 3')})).status===409,'conflicting answer overwrote accepted answer');
  check((await call('GET',prefix+'/guest/poll',first.token)).data.candidates.length===1,'unconfirmed ICE was removed or duplicated');
  check((await call('GET',prefix+'/guest/poll?iceAck=1',first.token)).data.candidates.length===0,'confirmed ICE not retired');
  // A host must be able to resume its session after being offline >45s.
  // Unauthenticated guests stay blocked until owner token is verified.
  const realClock=Date.now;
  try{
    Date.now=()=>realClock()+46_000;
    check((await call('GET',prefix+'/guest/poll',first.token)).status===503,
      'guest request ignored host outage');
    check((await call('GET',prefix+'/host/events?since=0','bad')).status===403,
      'unauthenticated host bypassed stale-room protection');
    check((await call('GET',prefix+'/host/events?since=0',ownerToken)).status===200,
      'valid host cannot resume after transient network failure');
  }finally{Date.now=realClock;}
  check((await call('POST',prefix+'/guest/leave',first.token,{})).status===200,
    'guest leave failed');
  check((await call('GET',prefix+'/guest/poll',first.token)).status===403,
    'revoked guest can still poll');
  check((await call('DELETE',prefix+'/host',ownerToken)).status===200,
    'host close failed');
  check((await call('GET',prefix+'/host/events?since=0',ownerToken)).status===404,
    'deleted room still active');

  // Four phones behind ONE router need repeated valid refresh/rejoin without
  // a shared-IP PIN lockout or a phantom fifth viewer.
  const recover=await call('POST','/api/rooms',admin,{});
  check(recover.status===201,'could not create independent recovery test room');
  const rp='/api/rooms/'+recover.data.room;
  const slots=[];
  for(let i=0;i<4;i++){
    const result=await call('POST',rp+'/join',null,{pin:recover.data.pin});
    check(result.status===200,'valid viewer failed to fill test room');
    slots.push(result.data);
  }
  check((await call('POST',rp+'/join',null,{pin:recover.data.pin,
    resumeToken:'f'.repeat(64)})).status===409,
    'an unowned resume token bypassed the four-viewer cap');
  let latest=slots[0];
  for(let i=0;i<12;i++){
    const oldToken=latest.token;
    const renewed=await call('POST',rp+'/join',null,{
      pin:recover.data.pin,resumeToken:oldToken});
    check(renewed.status===200,
      'rejoin '+i+' rejected: one-IP limit or stale peer slot was not reclaimed');
    latest=renewed.data;
    check((await call('GET',rp+'/guest/poll',oldToken)).status===403,
      'a replaced remote session token remains authorized');
  }
  check((await call('GET',rp+'/guest/poll',latest.token)).status===200,
    'the newest rejoin token was not authorized');
  check((await call('POST',rp+'/join',null,{pin:recover.data.pin})).status===409,
    'valid rejoin exceeded the exact four viewer capacity');
  for(let i=0;i<6;i++)
    check((await call('POST',rp+'/join',null,{pin:'99999x'})).status===403,
      'invalid PIN '+i+' did not fail with 403');
  check((await call('POST',rp+'/join',null,{pin:'99999x'})).status===429,
    'brute-force PIN retries were not throttled independently');
  check((await call('DELETE',rp+'/host',recover.data.ownerToken)).status===200,
    'independent test room was not released');
  // Hold all HTTP bodies until each request has crossed the initial limiter.
  // Count actual PIN verification calls, not merely the eventual HTTP status.
  const concurrent=await call('POST','/api/rooms',admin,{});
  check(concurrent.status===201,'concurrent test room created');
  const cp='/api/rooms/'+concurrent.data.room;
  const wrong=concurrent.data.pin==='000000'?'111111':'000000';
  const payload=JSON.stringify({pin:wrong});
  const held=[];let arrived=0,release,timeout;
  const allArrived=new Promise((resolve,reject)=>{
    release=resolve;timeout=setTimeout(()=>reject(Error('concurrent HTTP barrier timeout')),5000);
  });
  const observe=req=>{if(req.url===cp+'/join'&&++arrived===12)release();};
  server.on('request',observe);
  const originalHmac=crypto.createHmac,originalScrypt=crypto.scryptSync;let verifications=0;
  crypto.scryptSync=()=>{throw Error('Blocking PIN KDF invoked');};
  crypto.createHmac=function(...args){
    const hmac=originalHmac.apply(this,args),update=hmac.update;
    hmac.update=function(value,...rest){
      if(typeof value==='string'&&value.startsWith('cinema-pin-v1:'))verifications++;
      return update.call(this,value,...rest);
    };
    return hmac;
  };
  try{
    const responses=Array.from({length:12},()=>new Promise((resolve,reject)=>{
      const req=http.request(base+cp+'/join',{method:'POST',agent:false,headers:{
        'Content-Type':'application/json','Content-Length':Buffer.byteLength(payload)}},res=>{
        res.resume();res.on('end',()=>resolve(res.statusCode));
      });
      req.on('error',reject);held.push(req);req.flushHeaders();
    }));
    const allResponses=Promise.all(responses);allResponses.catch(()=>{});
    await allArrived;
    for(const req of held)req.end(payload);
    const statuses=await allResponses;
    check(statuses.filter(s=>s===403).length===6,'six invalid attempts admitted');
    check(statuses.filter(s=>s===429).length===6,'remaining concurrent attempts throttled');
    check(verifications===6,'concurrent attempts cannot bypass the cryptographic work budget');
  }finally{
    clearTimeout(timeout);server.off('request',observe);crypto.scryptSync=originalScrypt;crypto.createHmac=originalHmac;
    for(const req of held)req.destroy();
  }
  // Trusted proxy mode is enabled ONLY in this isolated HTTP test.
  // Exercise actual requests, not source regexes.
  process.env.TRUST_PROXY_CLIENT_IP='1';
  async function from(ip,pin,rawBody){
    const res=await fetch(base+cp+'/join',{method:'POST',headers:{'Content-Type':'application/json','X-Real-IP':ip},
      body:rawBody??JSON.stringify({pin})});
    await res.text();return res.status;
  }
  try{
    for(let i=1;i<=6;i++)check(await from('2001:db8:abcd:42::'+i,wrong)===403,'IPv6 prefix attempt '+i);
    check(await from('2001:0db8:abcd:0042:0000:0000:0000:abcd',wrong)===429,'rotating IPv6 suffix bypassed /64');
    for(let i=0;i<6;i++)check(await from(i%2?'::ffff:c000:201':'192.0.2.1',wrong)===403,'mapped IPv4 attempt '+i);
    check(await from('::ffff:192.0.2.1',wrong)===429,'mapped IPv4 bypassed canonical counter');
    // Fill the join request table with malformed JSON, not PIN failures.
    for(let i=1;i<=300;i++)check(await from('2001:db8:'+i.toString(16)+'::1',wrong,'{')===400,'full rate table rejected unrelated request '+i);
    check(await from('2001:db8:ffff:ffff::1',concurrent.data.pin)===200,'table saturation denied a new legitimate viewer');
    check(await from('2001:db8:abcd:42::a',wrong)===429,'live PIN counter lost under table pressure');
    // Six local + six IPv6 + six IPv4 failures already charged.
    for(let i=1;i<=12;i++)check(await from('2001:db8:ff00:'+i.toString(16)+'::1',wrong)===403,'room-wide attempt '+i);
    check(await from('198.51.100.10',wrong)===429,'distributed room PIN budget bypassed');
    const limited=await call('GET',cp+'/host/events?since=0',concurrent.data.ownerToken);
    check(limited.status===200&&limited.data.pinAccessLimitedUntil>Date.now(),'host cannot observe PIN budget lock');
    const realTime=Date.now;
    try{
      for(let elapsed=120_000;elapsed<=600_000;elapsed+=120_000){
        Date.now=()=>realTime()+elapsed;
        check((await call('GET',cp+'/host/events?since=0',concurrent.data.ownerToken)).status===200,'host heartbeat during PIN lock');
      }
      Date.now=()=>realTime()+601_000;
      check(await from('198.51.100.10',concurrent.data.pin)===200,'room PIN budget did not recover after expiry');
    }finally{Date.now=realTime;}
  }finally{delete process.env.TRUST_PROXY_CLIENT_IP;}
  check((await call('DELETE',cp+'/host',concurrent.data.ownerToken)).status===200,'concurrent test room released');
  // A token must expire even between periodic prune ticks. Refreshing the
  // host must not revive an expired guest.
  const expiring=await call('POST','/api/rooms',admin,{});
  check(expiring.status===201,'expiry test room created');
  const ep='/api/rooms/'+expiring.data.room;
  const guest=await call('POST',ep+'/join',null,{pin:expiring.data.pin});
  check(guest.status===200,'expiry guest joined');
  const time=Date.now;
  try{
    Date.now=()=>time()+61_000;
    check((await call('GET',ep+'/host/events?since=0',expiring.data.ownerToken)).status===200,'host can resume within grace period');
    check((await call('GET',ep+'/guest/poll',guest.data.token)).status===403,'expired peer cannot be revived before prune');
    const events=await call('GET',ep+'/host/events?since=0',expiring.data.ownerToken);
    check(!events.data.peers.includes(guest.data.peerId),'expired peer slot released');
    Date.now=()=>time()+250_000;
    check((await call('GET',ep+'/host/events?since=0',expiring.data.ownerToken)).status===404,'host grace expiry enforced without prune');
  }finally{Date.now=time;}
  const checkClock=Date.now;
  try{Date.now=()=>checkClock()+600_000;
  const {checkDeployment}=await import('../../quality/remote-deployment.mjs');
  const deployment=await checkDeployment({origin:base,commit:'e'.repeat(40),expectedTurn:true,local:true});
  check(deployment.health&&deployment.viewer&&!deployment.physicalRelayVerified,'deployment verification must not claim physical TURN');
  await assert.rejects(()=>checkDeployment({origin:base,commit:'f'.repeat(40),expectedTurn:true,local:true}),/Deployment commit differs/);
  await assert.rejects(()=>checkDeployment({origin:base,commit:'e'.repeat(40),expectedTurn:true}),/HTTPS required/);
  }finally{Date.now=checkClock;}
  check((await call('GET','/api/admin/metrics')).status===403,'anonymous broker metrics forbidden');
  check((await call('GET','/api/admin/metrics','wrong')).status===403,'invalid metrics credentials forbidden');
  const metrics=await call('GET','/api/admin/metrics',admin);
  check(metrics.status===200&&metrics.data.schema===1,'authenticated metrics available');
  check(metrics.data.counters.pinFailures>=30&&metrics.data.counters.roomLocks>=1,'security events counted');
  check(metrics.data.counters.requests>0&&metrics.data.activeRooms>=0,'bounded aggregate metrics');
  check(metrics.data.topology==='single-instance-in-memory','deployment topology explicit');
  check(!JSON.stringify(metrics.data).includes(ownerToken)&&!JSON.stringify(metrics.data).includes(room),'metrics contain no room credentials or identifiers');
  for(let i=0;i<9;i++)check((await call('GET','/api/admin/metrics',admin)).status===200,'metrics polling within budget');
  check((await call('GET','/api/admin/metrics',admin)).status===429,'metrics polling rate-limited');
  console.log('PASS CINEMA ZERO remote broker '+assertions+' contract checks');
}finally{
  await new Promise(resolve=>server.close(resolve));
}
