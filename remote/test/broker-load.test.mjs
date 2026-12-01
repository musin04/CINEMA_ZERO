// Isolated real HTTP broker capacity/restart test. Never targets a deployed broker.
import assert from 'node:assert/strict';
import {fork} from 'node:child_process';
import {once} from 'node:events';
import {performance} from 'node:perf_hooks';
const admin='a'.repeat(64), origin='https://cinema.load.invalid';
if(process.argv[2]==='--fixture'){
 const {server}=await import('../server.mjs');
 if(!server.listening)await once(server,'listening');
 assert.equal(server.address().address,'127.0.0.1','Load fixture must never bind public interfaces');
 // Bracket creation on the broker's own clock. Each response carries its own
 // bounds, even if the parent is suspended while the other rooms are created.
 server.prependListener('request',(req,res)=>{
  if(req.method!=='POST'||req.url!=='/api/rooms')return;
  const received=Date.now(),writeHead=res.writeHead;
  res.writeHead=function(status,...args){
   this.setHeader('X-Fixture-Creation-Window',received+','+Date.now());
   return writeHead.call(this,status,...args);
  };
 });
 process.send({port:server.address().port});
 process.on('disconnect',()=>{server.closeAllConnections();server.close();});
}else{
 let child,base,requests=0;
 const latencies=[];
 async function start(){
  const env={...process.env,PORT:'0',PUBLIC_ORIGIN:origin,CZ_ENROLLMENT_KEY:admin,
   CZ_STATE_FILE:':memory:',CZ_MAX_ROOMS:'10',CZ_ROOM_IDLE_SECONDS:'10800',
   CZ_BIND_LOOPBACK:'1',STUN_URL:'stun:127.0.0.1:9',TRUST_PROXY_CLIENT_IP:'1',TURN_AUTH_SECRET:'',TURN_URLS:'',CF_TURN_KEY_ID:'',CF_TURN_API_TOKEN:'',CINEMA_ANDROID_UPDATE_JSON:''};
  child=fork(new URL(import.meta.url),['--fixture'],{env,stdio:['ignore','ignore','inherit','ipc']});
  const proc=child;
  const port=await new Promise((resolve,reject)=>{
   const timer=setTimeout(()=>reject(Error('Fixture startup timed out')),10000);
   proc.once('message',m=>{clearTimeout(timer);resolve(m.port);});
   proc.once('exit',()=>{clearTimeout(timer);reject(Error('Fixture exited'));});
   proc.once('error',e=>{clearTimeout(timer);reject(e);});
  });
  base='http://127.0.0.1:'+port;
 }
 async function stop(){
  if(!child)return;
  const proc=child;child=null;
  if(proc.exitCode!==null||proc.signalCode!==null)return;
  const exited=once(proc,'exit');
  proc.kill('SIGKILL');await exited;
 }
 async function call(method,route,token,body,ip='192.0.2.1'){
  const at=performance.now();
  const response=await fetch(base+route,{method,signal:AbortSignal.timeout(6000),
   headers:{'X-Real-IP':ip,...(token?{Authorization:'Bearer '+token}:{}),...(body?{'Content-Type':'application/json'}:{})},
   body:body?JSON.stringify(body):undefined});
  const data=await response.json();
  if(method==='POST'&&route==='/api/rooms'&&response.status===201){
   const window=response.headers.get('x-fixture-creation-window');
   assert.match(window||'',/^\d+,\d+$/);
   const [received,replied]=window.split(',').map(Number);
   const creation=Date.parse(data.expiresAt)-3*60*60*1000;
   assert(creation>=received&&creation<=replied,'Three-hour expiry outside broker creation window');
  }
  requests++;latencies.push(performance.now()-at);
  assert(response.status<500,'Unexpected server error '+response.status);
  return {status:response.status,data};
 }
 async function expect(status,method,route,token,body,ip){
  const r=await call(method,route,token,body,ip);
  assert.equal(r.status,status,method+' expected '+status);return r.data;
 }
 const prefix=r=>'/api/rooms/'+r.room;
 const stats=()=>expect(200,'GET','/api/admin/metrics',admin);
 try{
  await start();
  await expect(403,'GET','/api/admin/metrics','invalid');
  const rooms=await Promise.all(Array.from({length:10},(_,i)=>expect(201,'POST','/api/rooms',admin,{},'192.0.2.'+(i<5?2:3))));
  await expect(429,'POST','/api/rooms',admin,{},'192.0.2.4');
  const viewers=await Promise.all(rooms.map(async r=>{
   const joins=await Promise.all(Array.from({length:5},()=>call('POST',prefix(r)+'/join',null,{pin:r.pin})));
   assert.equal(joins.filter(j=>j.status===200).length,4);
   assert.equal(joins.filter(j=>j.status===409).length,1);
   return joins.filter(j=>j.status===200).map(j=>j.data);
  }));
  const full=await stats();assert.equal(full.activeRooms,10);assert.equal(full.activePeers,40);assert.equal(full.pendingJoins,0);assert.equal(full.alerts.capacity,true);
  // Real concurrent signaling polling at the configured maximum (50 clients).
  for(let round=0;round<20;round++){
   await Promise.all(rooms.flatMap((r,i)=>[
    expect(200,'GET',prefix(r)+'/host/events?since=0',r.ownerToken),
    ...viewers[i].map(v=>expect(200,'GET',prefix(r)+'/guest/poll',v.token))
   ]));
  }
  // Recover every viewer slot after explicit leave; other rooms remain intact.
  await Promise.all(rooms.map(async(r,i)=>{
   const old=viewers[i][0];
   await expect(200,'POST',prefix(r)+'/guest/leave',old.token);
   await expect(403,'GET',prefix(r)+'/guest/poll',old.token);
   viewers[i][0]=await expect(200,'POST',prefix(r)+'/join',null,{pin:r.pin});
  }));
  const loaded=await stats();assert.equal(loaded.activePeers,40);assert.equal(loaded.counters.serverErrors,0);
  await Promise.all(rooms.slice(1).map(r=>expect(200,'DELETE',prefix(r)+'/host',r.ownerToken)));
  const drained=await stats();assert.equal(drained.activeRooms,1);assert.equal(drained.activePeers,4);
  const old=rooms[0];
  await stop();await start();
  const restarted=await stats();assert.equal(restarted.activeRooms,0);assert.equal(restarted.activePeers,0);
  const stale=await call('GET',prefix(old)+'/host/events?since=0',old.ownerToken);
  assert([404,410].includes(stale.status),'Previous room survived process restart unexpectedly');
  const fresh=await expect(201,'POST','/api/rooms',admin,{},'192.0.2.5');
  await expect(200,'POST',prefix(fresh)+'/join',null,{pin:fresh.pin});
  await expect(200,'DELETE',prefix(fresh)+'/host',fresh.ownerToken);
  const final=await stats();assert.equal(final.activeRooms,0);assert.equal(final.activePeers,0);
  latencies.sort((a,b)=>a-b);
  const percentile=p=>Math.round(latencies[Math.ceil(latencies.length*p)-1]*100)/100;
  console.log('PASS broker capacity '+JSON.stringify({requests,rooms:10,peers:40,p50Ms:percentile(.5),p95Ms:percentile(.95),p99Ms:percentile(.99),rssBytes:loaded.rssBytes,heapUsedBytes:loaded.heapUsedBytes,eventLoopP95Ms:loaded.eventLoopP95Ms,serverErrors:loaded.counters.serverErrors,restart:'ephemeral sessions lost; new rooms work'}));
 }finally{await stop();}
}
