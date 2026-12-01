import crypto from 'node:crypto';

export const SIGNAL_TTL=120_000;
export const CREATE_TTL=120_000;
export const validCreationKey=value=>typeof value==='string'&&/^[a-f0-9]{8}-[a-f0-9]{4}-4[a-f0-9]{3}-[89ab][a-f0-9]{3}-[a-f0-9]{12}$/i.test(value);
const ROOM=/^[0-9a-f]{40}$/;
const PEER=/^r[0-9a-f]{24}$/;
const coarse=time=>Math.floor(time/15000)*15000;
export function integerOption(value,fallback,min,max){
  if(value==null||value==='')return fallback;
  const parsed=Number(value);
  if(!Number.isSafeInteger(parsed)||parsed<min||parsed>max)throw Error('Invalid numeric broker configuration');
  return parsed;
}
export const tokenDigest=value=>crypto.createHash('sha256').update(String(value||'')).digest('hex');
export function stateKey(env){
  const secret=env.CZ_STATE_SECRET;
  if(!secret||secret.length<32||secret===env.CZ_ENROLLMENT_KEY)throw Error('An independent private state key of at least 32 characters is required');
  return crypto.createHmac('sha256',secret).update('cinema-cloud-zero/state/v1').digest();
}
const roomTag=(key,prefix)=>crypto.createHmac('sha256',key).update('routing/'+prefix).digest('hex').slice(0,16);
export function signedRoomId(key){
  const prefix=crypto.randomBytes(12).toString('hex');
  return prefix+roomTag(key,prefix);
}
export function creationCredentials(key,id,nonce){
  const mac=purpose=>crypto.createHmac('sha256',key).update(JSON.stringify([purpose,id,nonce])).digest();
  let number,index=0;
  do{number=mac('creation-pin/'+index++).readUInt32BE(0);}while(number>=4294000000);
  return {pin:String(number%1000000).padStart(6,'0'),ownerToken:mac('creation-owner').toString('hex')};
}
export function validRoomId(key,id){
  return ROOM.test(id)&&crypto.timingSafeEqual(Buffer.from(id.slice(24)),Buffer.from(roomTag(key,id.slice(0,24))));
}
function seal(key,scope,json){
  const iv=crypto.randomBytes(12),cipher=crypto.createCipheriv('aes-256-gcm',key,iv);
  cipher.setAAD(Buffer.from('cinema/v1/'+scope));
  const ciphertext=Buffer.concat([cipher.update(json,'utf8'),cipher.final()]);
  return Buffer.concat([iv,cipher.getAuthTag(),ciphertext]).toString('base64');
}
function open(key,scope,packet){
  const bytes=Buffer.from(packet,'base64');
  const cipher=crypto.createDecipheriv('aes-256-gcm',key,bytes.subarray(0,12));
  cipher.setAAD(Buffer.from('cinema/v1/'+scope));cipher.setAuthTag(bytes.subarray(12,28));
  return JSON.parse(Buffer.concat([cipher.update(bytes.subarray(28)),cipher.final()]).toString());
}
export function nodeSql(db){
  const statements=new Map();
  function statement(q){if(!statements.has(q))statements.set(q,db.prepare(q));return statements.get(q);}
  return {rows:(q,...v)=>statement(q).all(...v),exec:(q,...v)=>statement(q).run(...v),
    transaction:fn=>{db.exec('BEGIN IMMEDIATE');try{const result=fn();db.exec('COMMIT');return result;}catch(e){db.exec('ROLLBACK');throw e;}}};
}
export function durableSql(storage){
  return {rows:(q,...v)=>[...storage.sql.exec(q,...v)],exec:(q,...v)=>storage.sql.exec(q,...v),
    transaction:fn=>storage.transactionSync(fn)};
}
const ROOM_FIELDS=['id','owner','pinFailures','sequence','chat','chatSeq','chatBudget','hostChatAt','revision','hostAck','hostDelivered','relayBytes','frozen','turnExpiry','creationProof','creationUntil'];
const PEER_FIELDS=['id','token','chatAt','answerAck','iceSeq','iceAck','iceDelivered','iceCount','error','offerDigest','answerDigest','offerMids','answerMids','turnUsername','previousId','relayBytes'];
const pick=(obj,fields)=>Object.fromEntries(fields.filter(k=>obj[k]!==undefined).map(k=>[k,obj[k]]));
function emptyPeer(p){
  return {...p,answer:'',offer:false,offerSdp:'',candidates:[],iceKeys:new Set(),guestIceKeys:new Set()};
}
export class RoomStorage{
  constructor(sql,key){
    this.sql=sql;this.key=key;
    sql.transaction(()=>{
      sql.exec('CREATE TABLE IF NOT EXISTS cinema_schema (version INTEGER PRIMARY KEY)');
      const versions=sql.rows('SELECT version FROM cinema_schema');
      if(!versions.length)sql.exec('INSERT INTO cinema_schema VALUES (1)');
      else if(versions.length!==1||versions[0].version!==1)throw Error('Unsupported Cinema storage schema');
      sql.exec('CREATE TABLE IF NOT EXISTS rooms (id TEXT PRIMARY KEY, expires INTEGER NOT NULL, data TEXT NOT NULL)');
      sql.exec('CREATE INDEX IF NOT EXISTS rooms_expiry ON rooms(expires)');
      sql.exec('CREATE TABLE IF NOT EXISTS pending (room TEXT NOT NULL, peer TEXT NOT NULL, expires INTEGER NOT NULL, data TEXT NOT NULL, PRIMARY KEY(room,peer))');
      sql.exec('CREATE INDEX IF NOT EXISTS pending_expiry ON pending(expires)');
      sql.exec('CREATE TABLE IF NOT EXISTS budget (scope TEXT PRIMARY KEY, period INTEGER NOT NULL, grants INTEGER NOT NULL, bytes INTEGER NOT NULL)');
      sql.exec('CREATE TABLE IF NOT EXISTS creation_routes (proof TEXT PRIMARY KEY, room TEXT NOT NULL, expires INTEGER NOT NULL)');
      sql.exec('CREATE INDEX IF NOT EXISTS creation_expiry ON creation_routes(expires)');
      sql.exec('CREATE TABLE IF NOT EXISTS closed_creations (room TEXT PRIMARY KEY, expires INTEGER NOT NULL)');
    });
  }
  count(){return this.sql.rows('SELECT COUNT(*) AS n FROM rooms')[0].n;}
  routeCreation(proof,now){
    if(!proof)return signedRoomId(this.key);
    return this.sql.transaction(()=>{
      const current=this.sql.rows('SELECT room FROM creation_routes WHERE proof=? AND expires>?',proof,now)[0];
      if(current)return current.room;
      const id=signedRoomId(this.key);
      this.sql.exec('INSERT OR REPLACE INTO creation_routes VALUES (?,?,?)',proof,id,now+CREATE_TTL);
      return id;
    });
  }
  closedUntil(id){return this.sql.rows('SELECT expires FROM closed_creations WHERE room=?',id)[0]?.expires||0;}
  save(r,failures,now){
    const peers=[...r.peers.values()];
    const durable={...pick(r,ROOM_FIELDS),schema:1,hostSeen:coarse(r.hostSeen),
      expires:coarse(r.expires),pinKey:r.pinKey.toString('hex'),pinDigest:r.pinDigest.toString('hex'),
      failures:[...(failures||[])].filter(([,v])=>v.until>now),
      leaves:r.events.filter(e=>e.type==='leave'&&e.seq>r.hostAck),
      requests:r.requests||[],turnUsers:[...r.turnUsers],peers:peers.map(p=>({...pick(p,PEER_FIELDS),seen:coarse(p.seen)}))};
    const json=JSON.stringify(durable),previous=r.diskSignals||new Map(),next=new Map(),writes=[];
    for(const p of peers){
      if(!(p.signalUntil>now))continue;
      const events=r.events.filter(e=>e.id===p.id&&e.seq>r.hostAck&&e.type!=='leave');
      const packet={events,offer:p.answerAck?'':p.offerSdp,answer:p.answerAck?'':p.answer,candidates:p.candidates,
        iceKeys:[...p.iceKeys],guestIceKeys:[...p.guestIceKeys]};
      if(!events.length&&!packet.offer&&!packet.answer&&!packet.candidates.length&&!packet.iceKeys.length&&!packet.guestIceKeys.length)continue;
      const data=JSON.stringify(packet),hash=tokenDigest(data+':'+p.signalUntil);
      next.set(p.id,hash);
      if(previous.get(p.id)!==hash)writes.push([p.id,p.signalUntil,data]);
    }
    const deleted=[...previous.keys()].filter(id=>!next.has(id));
    if(r.diskState===json&&!writes.length&&!deleted.length)return;
    this.sql.transaction(()=>{
      if(r.diskState!==json)this.sql.exec('INSERT INTO rooms VALUES (?,?,?) ON CONFLICT(id) DO UPDATE SET expires=excluded.expires,data=excluded.data',
        r.id,durable.expires,seal(this.key,r.id,json));
      for(const [id,expires,data] of writes)this.sql.exec('INSERT INTO pending VALUES (?,?,?,?) ON CONFLICT(room,peer) DO UPDATE SET expires=excluded.expires,data=excluded.data',
        r.id,id,expires,seal(this.key,r.id+'/'+id,data));
      for(const id of deleted)this.sql.exec('DELETE FROM pending WHERE room=? AND peer=?',r.id,id);
    });
    r.diskState=json;r.diskSignals=next;
  }
  load(id,now){
    const row=this.sql.rows('SELECT expires,data FROM rooms WHERE id=?',id)[0];
    if(!row)return null;
    if(row.expires<=now){this.remove(id);return null;}
    const doc=open(this.key,id,row.data);
    const r={...doc,pinKey:Buffer.from(doc.pinKey,'hex'),pinDigest:Buffer.from(doc.pinDigest,'hex'),
      events:[...doc.leaves],peers:new Map(doc.peers.map(p=>[p.id,emptyPeer(p)])),pendingJoins:0,
      turnUsers:new Set(doc.turnUsers),hostIcePromise:null,restoredSequence:doc.sequence,diskState:JSON.stringify(doc),diskSignals:new Map()};
    for(const item of this.sql.rows('SELECT peer,expires,data FROM pending WHERE room=?',id)){
      const p=r.peers.get(item.peer);
      if(!p||item.expires<=now){this.sql.exec('DELETE FROM pending WHERE room=? AND peer=?',id,item.peer);continue;}
      const packet=open(this.key,id+'/'+item.peer,item.data);
      Object.assign(p,{offer:!!packet.offer,offerSdp:packet.offer,answer:packet.answer,candidates:packet.candidates,
        signalUntil:item.expires,iceKeys:new Set(packet.iceKeys),guestIceKeys:new Set(packet.guestIceKeys)});
      r.events.push(...packet.events);
      r.diskSignals.set(p.id,tokenDigest(JSON.stringify(packet)+':'+item.expires));
    }
    for(const p of r.peers.values()){
      if((p.offerDigest&&!p.offer&&!p.answerAck)||(!p.signalUntil&&p.iceAck<p.iceSeq))
        p.error='Es necesario renegociar la conexión';
    }
    r.events.sort((a,b)=>a.seq-b.seq);
    return r;
  }
  remove(id,retryUntil=0){this.sql.transaction(()=>{
    this.sql.exec('DELETE FROM pending WHERE room=?',id);this.sql.exec('DELETE FROM rooms WHERE id=?',id);
    if(retryUntil)this.sql.exec('INSERT OR REPLACE INTO closed_creations VALUES (?,?)',id,retryUntil);
  });}
  sweep(now){this.sql.transaction(()=>{
    this.sql.exec('DELETE FROM pending WHERE expires<=?',now);
    this.sql.exec('DELETE FROM rooms WHERE expires<=?',now);
    this.sql.exec('DELETE FROM budget WHERE period<?',Math.floor(now/86400000));
    this.sql.exec('DELETE FROM creation_routes WHERE expires<=?',now);
    this.sql.exec('DELETE FROM closed_creations WHERE expires<=?',now);
  });}
  exportRoom(id,now){
    const row=this.sql.rows('SELECT data FROM rooms WHERE id=? AND expires>?',id,now)[0];
    if(!row)throw Object.assign(Error('Sala no disponible'),{status:404});
    return seal(this.key,'transfer/'+id,JSON.stringify(open(this.key,id,row.data)));
  }
  importRoom(id,archive,now){
    let doc;
    try{
      if(!validRoomId(this.key,id)||typeof archive!=='string'||archive.length>380000)throw Error();
      doc=open(this.key,'transfer/'+id,archive);
      if(doc.schema!==1||doc.id!==id||doc.expires<=now||doc.peers.some(p=>!PEER.test(p.id)))throw Error();
    }catch{throw Object.assign(Error('Archivo incompatible o caducado'),{status:400});}
    doc.turnUsers=[];doc.turnExpiry={};doc.hostSeen=0;
    for(const p of doc.peers){p.established=false;p.answerAck=false;p.error='Vuelve a negociar la conexión';p.turnUsername='';}
    this.sql.exec('INSERT INTO rooms VALUES (?,?,?)',id,doc.expires,seal(this.key,id,JSON.stringify(doc)));
  }
  reserveRelay(id,env,now){
    const grants=integerOption(env.CZ_RELAY_GRANTS_PER_DAY,0,0,100000);
    const session=integerOption(env.CZ_RELAY_SESSION_GRANTS,0,0,10000);
    const quota=integerOption(env.CZ_RELAY_BUDGET_BYTES,0,0,Number.MAX_SAFE_INTEGER);
    const perGrant=integerOption(env.CZ_RELAY_GRANT_BYTES,0,0,Number.MAX_SAFE_INTEGER);
    const day=Math.floor(now/86400000);
    this.sql.transaction(()=>{
      for(const [scope,max] of [['global',grants],[id,session]]){
        const row=this.sql.rows('SELECT grants,bytes FROM budget WHERE scope=? AND period=?',scope,day)[0]||{grants:0,bytes:0};
        const bytes=scope==='global'?quota:integerOption(env.CZ_RELAY_SESSION_BYTES,quota,0,Number.MAX_SAFE_INTEGER);
        if(!max||!perGrant||row.grants>=max||row.bytes+perGrant>bytes)throw Object.assign(Error('Presupuesto de relé agotado'),{status:429});
        this.sql.exec('INSERT OR REPLACE INTO budget VALUES (?,?,?,?)',scope,day,row.grants+1,row.bytes+perGrant);
      }
    });
  }
}
