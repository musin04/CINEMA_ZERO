import assert from 'node:assert/strict';
import {fork} from 'node:child_process';
import {once} from 'node:events';
import {mkdtemp,readFile,rm} from 'node:fs/promises';
import {tmpdir} from 'node:os';
import {join} from 'node:path';
import {DatabaseSync} from 'node:sqlite';
import {randomUUID} from 'node:crypto';
import {RoomStorage,nodeSql,stateKey} from '../room-storage.mjs';
import {portableRoom,videoOffer as offer} from './portable-room.mjs';

if(process.argv[2]==='fixture'){
  const original=Date.now.bind(Date);let offset=0;
  Date.now=()=>original()+offset;
  const {server}=await import('../server.mjs');
  if(!server.listening)await once(server,'listening');
  process.send(server.address().port);
  process.on('message',ms=>{offset+=ms;process.send('advanced');});
}else{
  const dir=await mkdtemp(join(tmpdir(),'cinema-cloud-zero-'));
  const file=join(dir,'rooms.sqlite'),admin='a'.repeat(48),migration='m'.repeat(48);
  let proc,base;
  const env={...process.env,PORT:'0',CZ_BIND_LOOPBACK:'1',CZ_ENROLLMENT_KEY:admin,CZ_MIGRATION_KEY:migration,
    PUBLIC_ORIGIN:'https://cinema.example',CZ_STATE_FILE:file,TRUST_PROXY_CLIENT_IP:'1',CZ_RELAY_MODE:'zero-cost',
    TURN_AUTH_SECRET:'',TURN_URLS:'',CF_TURN_KEY_ID:'fixture_id',CF_TURN_API_TOKEN:'t'.repeat(48),CZ_STATE_SECRET:'s'.repeat(48)};
  async function start(){
    proc=fork(new URL(import.meta.url),['fixture'],{env,stdio:['ignore','ignore','inherit','ipc']});
    const [port]=await once(proc,'message',{signal:AbortSignal.timeout(10000)});
    base='http://127.0.0.1:'+port;
  }
  async function stop(){if(proc){const done=once(proc,'exit');proc.kill('SIGKILL');await done;proc=null;}}
  async function advance(ms){const done=once(proc,'message');proc.send(ms);await done;}
  function call(path,method='GET',token,body,ip='192.0.2.1',headers={}){
    return fetch(base+path,{method,signal:AbortSignal.timeout(7000),headers:{...headers,'X-Real-IP':ip,
      ...(token?{Authorization:'Bearer '+token}:{}),...(body?{'Content-Type':'application/json'}:{})},body:body?JSON.stringify(body):undefined});
  }
  async function json(status,...args){
    const res=await call(...args),data=await res.json();
    assert.equal(res.status,status,JSON.stringify(data.error));return data;
  }
  try{
    await start();
    const creationArgs=['/api/rooms','POST',admin,{},'192.0.2.220',{'Idempotency-Key':randomUUID()}];
    const [receipt,retry]=await Promise.all([json(201,...creationArgs),json(201,...creationArgs)]);
    assert.equal(receipt.room,retry.room);assert.equal(receipt.ownerToken,retry.ownerToken);assert.equal(receipt.pin,retry.pin);
    const rooms=await Promise.all(Array.from({length:12},(_,i)=>json(201,'/api/rooms','POST',admin,{},'192.0.2.'+(i+10))));
    const room=rooms[0],path='/api/rooms/'+room.room;
    const {viewer}=await portableRoom(call,room);
    await json(200,path+'/guest/offer','POST',viewer.token,{sdp:offer});
    await stop();await start();
    assert.equal((await json(201,...creationArgs)).ownerToken,receipt.ownerToken);
    await json(200,'/api/rooms/'+receipt.room+'/host','DELETE',receipt.ownerToken);
    await json(410,...creationArgs);
    const pending=await json(200,path+'/host/events','GET',room.ownerToken);
    assert.equal(pending.events[0].sdp,offer);assert.equal(pending.chat[0].seq,1);
    await json(200,path+'/host/events?since='+pending.events[0].seq,'GET',room.ownerToken);
    await json(200,path+'/host/peer','POST',room.ownerToken,{id:viewer.peerId,answer:offer.replace('actpass','active')});
    await stop();await start();
    assert.equal((await json(200,path+'/guest/poll','GET',viewer.token)).answer,offer.replace('actpass','active'));
    await json(200,path+'/guest/poll?answerSeen=1','GET',viewer.token);
    await stop();await start();
    const lateIce={mid:'0',line:0,candidate:'candidate:late 1 UDP 123 192.0.2.1 5000 typ host'};
    await json(200,path+'/guest/candidate','POST',viewer.token,lateIce);
    await json(400,path+'/guest/candidate','POST',viewer.token,{...lateIce,mid:'unused'});
    await json(200,path+'/guest/candidate','POST',viewer.token,lateIce);
    const future=await json(200,path+'/host/events?since=999999','GET',room.ownerToken);
    assert.equal(future.reset,true);
    const late=await json(200,path+'/host/events?since='+pending.events[0].seq,'GET',room.ownerToken);
    assert.deepEqual(late.events.map(event=>event.type),['ice']);
    const restart={peerId:viewer.peerId,sdp:offer.replace('ufrag:abcd','ufrag:efgh')};
    const renewed=await json(200,path+'/guest/restart','POST',viewer.token,restart);
    assert.notEqual(renewed.peerId,viewer.peerId);
    assert.equal((await json(200,path+'/guest/restart','POST',viewer.token,restart)).peerId,renewed.peerId);
    await json(404,path+'/host/peer','POST',room.ownerToken,{id:viewer.peerId,answer:offer.replace('actpass','active')});
    await json(403,path+'/admin/transfer','GET',room.ownerToken);
    await json(200,path+'/admin/freeze','POST',migration);
    await json(423,path+'/host/events','GET',room.ownerToken);
    const backup=await json(200,path+'/admin/transfer','GET',migration);
    await json(409,path+'/admin/transfer','POST',migration,backup);
    await json(200,path+'/admin/thaw','POST',migration);
    await json(200,path+'/host','DELETE',room.ownerToken);
    await json(400,path+'/admin/transfer','POST',migration,{archive:'xxxx'});
    await json(201,path+'/admin/transfer','POST',migration,backup);
    await json(423,path+'/host/events','GET',room.ownerToken);
    await json(200,path+'/admin/thaw','POST',migration);
    await json(503,path+'/guest/poll','GET',viewer.token);
    const restored=await json(200,path+'/host/events','GET',room.ownerToken);
    assert.equal(restored.chat[0].text,'Prueba de continuidad');
    assert.match((await json(200,path+'/guest/poll?iceAck=17','GET',viewer.token)).error,/negociar/);
    const started=Date.parse(room.expiresAt);
    for(let i=0;i<4;i++){await advance(3600000);await json(200,path+'/host/events','GET',room.ownerToken);}
    await advance(21*3600000);
    await json(503,path+'/guest/poll','GET',viewer.token);
    const recovered=await json(200,path+'/host/events','GET',room.ownerToken);
    assert.equal(recovered.chat.length,1);assert(started<Date.now()+25*3600000);
    await advance(25*3600000);await json(404,path+'/host/events','GET',room.ownerToken);
    await stop();
    for(const name of [file,file+'-wal']){
      const bytes=await readFile(name).catch(()=>Buffer.alloc(0));
      for(const value of [room.ownerToken,viewer.token,offer,restart.sdp,'Prueba de continuidad'])assert(!bytes.includes(Buffer.from(value)));
    }
    const db=new DatabaseSync(':memory:');
    try{
      const store=new RoomStorage(nodeSql(db),stateKey(env));
      const policy={CZ_RELAY_GRANTS_PER_DAY:'3',CZ_RELAY_SESSION_GRANTS:'2',CZ_RELAY_GRANT_BYTES:'100',CZ_RELAY_BUDGET_BYTES:'300',CZ_RELAY_SESSION_BYTES:'100'};
      assert.throws(()=>store.reserveRelay('roomA',{...policy,CZ_RELAY_BUDGET_BYTES:'0'},1),{status:429});
      store.reserveRelay('roomA',policy,1);
      assert.throws(()=>store.reserveRelay('roomA',policy,2),{status:429});
      store.reserveRelay('roomB',policy,3);store.reserveRelay('roomC',policy,4);
      assert.throws(()=>store.reserveRelay('roomD',policy,5),{status:429});
      store.reserveRelay('roomA',policy,86400000);
    }finally{db.close();}
    console.log('PASS 12 independent rooms, three abrupt restarts, late trickle after SDP retirement, cursor recovery, idempotent ICE restart, authenticated restore, 25h virtual activity horizon and atomic relay budgets');
  }finally{await stop();await rm(dir,{recursive:true,force:true});}
}
