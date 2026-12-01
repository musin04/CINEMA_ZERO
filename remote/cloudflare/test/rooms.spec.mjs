import {env,exports as workers} from 'cloudflare:workers';
import {evictDurableObject,abortAllDurableObjects,runInDurableObject,runDurableObjectAlarm} from 'cloudflare:test';
import {expect,it} from 'vitest';
import {portableRoom,videoOffer} from '../../test/portable-room.mjs';

const origin='https://cinema.example',admin='e'.repeat(48);
function call(path,method='GET',token,body,headers={}){
  return workers.default.fetch(new Request(origin+path,{method,headers:{
    ...headers,...(token?{Authorization:'Bearer '+token}:{}),...(body?{'Content-Type':'application/json'}:{})},
    body:body?JSON.stringify(body):undefined}));
}
async function json(status,...args){
  const res=await call(...args),data=await res.json();
  expect(res.status,JSON.stringify(data.error)).toBe(status);
  return data;
}
const make=ip=>json(201,'/api/rooms','POST',admin,{}, {'cf-connecting-ip':ip});
it('requires HTTPS at the public Worker and advertises HSTS on the viewer',async()=>{
  const plain='http://cinema.example';
  const health=await workers.default.fetch(new Request(plain+'/health'));
  expect(health.status).toBe(403);
  const create=await workers.default.fetch(new Request(plain+'/api/rooms',{method:'POST',headers:{Authorization:'Bearer '+admin}}));
  expect(create.status).toBe(403);
  const page=await call('/watch/'+'0'.repeat(40));
  expect(page.status).toBe(200);
  expect(page.headers.get('Strict-Transport-Security')).toBe('max-age=31536000');
  const local=await workers.default.fetch(new Request('http://127.0.0.1/health'));
  expect(local.status).toBe(200);
});
it('validates late trickle after eviction without retaining the acknowledged transport descriptions',async()=>{
  const room=await make('192.0.2.219'),path='/api/rooms/'+room.room,stub=env.ROOMS.getByName(room.room);
  const v=await json(200,path+'/join','POST',null,{pin:room.pin}),answer=videoOffer.replace('actpass','active');
  await json(200,path+'/guest/offer','POST',v.token,{sdp:videoOffer});
  const {seq}=await json(200,path+'/host/events','GET',room.ownerToken);
  await json(200,path+'/host/events?since='+seq,'GET',room.ownerToken);
  await json(200,path+'/host/peer','POST',room.ownerToken,{id:v.peerId,answer});
  expect((await json(200,path+'/guest/poll','GET',v.token)).answer===answer).toBe(true);
  await json(200,path+'/guest/poll?answerSeen=1','GET',v.token);
  expect(await runInDurableObject(stub,(_,ctx)=>ctx.storage.sql.exec('SELECT COUNT(*) AS n FROM pending').one().n)).toBe(0);
  await evictDurableObject(stub);
  const ice={mid:'0',line:0,candidate:'candidate:late 1 UDP 123 192.0.2.1 5000 typ host'};
  await json(400,path+'/guest/candidate','POST',v.token,{...ice,mid:'unused'});
  await json(200,path+'/guest/candidate','POST',v.token,ice);
  await evictDurableObject(stub);
  await json(200,path+'/guest/candidate','POST',v.token,ice);
  const events=await json(200,path+'/host/events?since='+seq,'GET',room.ownerToken);
  expect(events.events.map(e=>e.type)).toEqual(['ice']);
});
it('replays a lost creation receipt through both cold actors and respects explicit closure',async()=>{
  const headers={'cf-connecting-ip':'192.0.2.217','Idempotency-Key':crypto.randomUUID()};
  const retry=()=>json(201,'/api/rooms','POST',admin,{},headers);
  const [a,b]=await Promise.all([retry(),retry()]);
  expect(a.room).toBe(b.room);expect(a.ownerToken===b.ownerToken&&a.pin===b.pin).toBe(true);
  await evictDurableObject(env.ROOMS.getByName(a.room));await evictDurableObject(env.GATE.getByName('admission-v1'));
  expect((await retry()).watchUrl===a.watchUrl).toBe(true);
  await json(200,'/api/rooms/'+a.room+'/host','DELETE',a.ownerToken);
  await evictDurableObject(env.ROOMS.getByName(a.room));
  await json(410,'/api/rooms','POST',admin,{},headers);
});
it('matches the Node HTTP authentication, chat and consumption transcript',async()=>{
  const room=await make('192.0.2.230');
  const {transcript}=await portableRoom(call,room);
  expect(transcript).toEqual([200,403,200,200,409,200,200,200,200]);
});
const next=ws=>new Promise((resolve,reject)=>{
  const timer=setTimeout(()=>reject(Error('WebSocket delivery timed out')),3500);
  ws.addEventListener('message',e=>{clearTimeout(timer);resolve(JSON.parse(e.data).revision);},{once:true});
});
it('retains the authenticated sockets and coalesces revisions across actual hibernation',async()=>{
  const room=await make('192.0.2.1'),path='/api/rooms/'+room.room,stub=env.ROOMS.getByName(room.room);
  const guest=await json(200,path+'/join','POST',null,{pin:room.pin});
  const {ticket}=await json(200,path+'/guest/socket-ticket','POST',guest.token);
  const headers={upgrade:'websocket',origin,'sec-websocket-protocol':'cinema.v1, ticket.'+ticket};
  await json(403,path+'/guest/socket','GET',null,null,{...headers,origin:'https://other.invalid'});
  const connected=await call(path+'/guest/socket','GET',null,null,headers);
  expect(connected.status).toBe(101);
  const ws=connected.webSocket,initial=next(ws);ws.accept();
  const first=await initial;
  await json(403,path+'/guest/socket','GET',null,null,headers);
  await evictDurableObject(stub);
  const requestId='hibernation-msg-1';
  await json(200,path+'/host/chat','POST',room.ownerToken,{text:'Mensaje tras hibernar',requestId});
  const repeated=await json(200,path+'/host/chat','POST',room.ownerToken,{text:'Mensaje tras hibernar',requestId});
  expect(repeated.chat).toHaveLength(1);
  await json(200,path+'/guest/chat','POST',guest.token,{text:'Confirmado por el espectador'});
  expect(await runInDurableObject(stub,(_,ctx)=>ctx.getWebSockets()[0].deserializeAttachment().sent)).toBe(first);
  const delivery=next(ws);ws.send(JSON.stringify({ack:first}));
  const revision=await delivery;expect(revision).toBe(first+2);
  const state=await json(200,path+'/guest/poll','GET',guest.token);
  expect(state.chat.map(m=>m.text)).toEqual(['Mensaje tras hibernar','Confirmado por el espectador']);
  ws.send(JSON.stringify({ack:revision}));ws.close(1000);
  await abortAllDurableObjects();
  expect((await json(200,path+'/host/events','GET',room.ownerToken)).chat).toHaveLength(2);
  expect((await json(200,path+'/guest/poll','GET',guest.token)).chat).toHaveLength(2);
  await json(200,path+'/host','DELETE',room.ownerToken);
  await json(404,path+'/guest/poll','GET',guest.token);
});
it('rolls back a storage failure before acknowledging and reclaims storage on an idle alarm',async()=>{
  const room=await make('192.0.2.220'),path='/api/rooms/'+room.room,stub=env.ROOMS.getByName(room.room);
  await runInDurableObject(stub,instance=>{
    const save=instance.store.save;
    instance.store.save=function(...args){this.save=save;throw Error('fixture storage exhausted');};
  });
  await json(503,path+'/host/chat','POST',room.ownerToken,{text:'No confirmado'});
  expect((await json(200,path+'/host/events','GET',room.ownerToken)).chat).toEqual([]);
  await runInDurableObject(stub,instance=>{instance.broker.loadRoom(instance.id).expires=Date.now()-1;});
  expect(await runDurableObjectAlarm(stub)).toBe(true);
  await json(404,path+'/host/events','GET',room.ownerToken);
  expect(await runInDurableObject(stub,(_,ctx)=>[...ctx.storage.sql.exec("SELECT name FROM sqlite_schema WHERE name='rooms'")])).toEqual([]);
});
it('isolates twelve concurrent room actors, enforces admission and preserves zero-cost defaults',async()=>{
  const rooms=await Promise.all(Array.from({length:12},(_,i)=>make('192.0.2.'+(20+i))));
  expect(new Set(rooms.map(r=>r.room)).size).toBe(12);
  const room=rooms[0],path='/api/rooms/'+room.room;
  await json(403,path+'/host/events','GET',rooms[1].ownerToken);
  const joins=await Promise.all(Array.from({length:5},()=>call(path+'/join','POST',null,{pin:room.pin})));
  expect(joins.map(r=>r.status).sort()).toEqual([200,200,200,200,409]);
  const ice=await json(200,path+'/host/turn','GET',room.ownerToken);
  expect(ice.iceServers).toEqual([{urls:['stun:stun.cloudflare.com:3478']}]);
  for(let i=0;i<5;i++)await make('198.51.100.1');
  await evictDurableObject(env.GATE.getByName('admission-v1'));
  await json(429,'/api/rooms','POST',admin,{}, {'cf-connecting-ip':'198.51.100.1'});
  const page=await call('/watch/'+room.room);
  expect(page.status).toBe(200);expect(await page.text()).toContain('viewer.js');
  expect((await call('/watch/viewer.js')).status).toBe(200);
  expect(await runInDurableObject(env.ROOMS.getByName(room.room),(_,ctx)=>ctx.storage.sql.exec('SELECT COUNT(*) AS n FROM rooms').one().n)).toBe(1);
});
