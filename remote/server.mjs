import http from 'node:http';
import crypto from 'node:crypto';
import { isIP } from 'node:net';
import { monitorEventLoopDelay, performance } from 'node:perf_hooks';
import { readFile } from 'node:fs/promises';
import { stableUpdateManifest } from './update-manifest.mjs';
import { validAnswer, validOffer, candidateMatches, validCandidate, MAX_HOST_ICE, candidateKey } from './signaling.mjs';

const PORT = Number(process.env.PORT || 3000);
const ORIGIN = (process.env.PUBLIC_ORIGIN || '').replace(/\/$/, '');
const ENROLLMENT_KEY = process.env.CZ_ENROLLMENT_KEY || '';
const TURN_SECRET = process.env.TURN_AUTH_SECRET || '';
const TURN_URLS = (process.env.TURN_URLS || '').split(',').map(x => x.trim()).filter(Boolean);
const STUN_URL = process.env.STUN_URL || 'stun:stun.cloudflare.com:3478';
const CF_TURN_KEY_ID=process.env.CF_TURN_KEY_ID||'';
const CF_TURN_API_TOKEN=process.env.CF_TURN_API_TOKEN||'';
const CF_TURN=!!CF_TURN_KEY_ID&&!!CF_TURN_API_TOKEN;
const TURN_ENABLED=!!TURN_SECRET||CF_TURN;
const updateManifest=stableUpdateManifest(process.env.CINEMA_ANDROID_UPDATE_JSON||'');
const deploymentCommit=/^[a-f0-9]{40}$/.test(process.env.RAILWAY_GIT_COMMIT_SHA||'')?process.env.RAILWAY_GIT_COMMIT_SHA:null;
const MAX_ROOMS = 10;
const MAX_PEERS = 4;
const ROOM_TTL_MS = 3 * 60 * 60 * 1000;
const PEER_TTL_MS = 60_000;
const rooms = new Map();
const attempts = new Map();
// Bounded per-scope counters; overflow buckets preserve live counters instead
// of evicting them or denying every new address when a table fills.
const MAX_RATE_ENTRIES=256, OVERFLOW_BUCKETS=64;
const RATE_SECRET=crypto.randomBytes(32);
const PIN_FAILURE_LIMIT=30, PIN_FAILURE_WINDOW=600_000;
const random = n => crypto.randomBytes(n).toString('hex');
const now = () => Date.now();
// Aggregate operational metrics, no IP addresses, room IDs, tokens, PINs,
// URLs, SDP, messages or individual request logs.
const metrics={requests:0,completed:0,clientErrors:0,serverErrors:0,throttled:0,pinFailures:0,roomLocks:0,turnRevokeFailures:0,turnRevokeExhausted:0,latencyMsTotal:0};
const loopDelay=monitorEventLoopDelay({resolution:20});
loopDelay.enable();
const increment=(name,by=1)=>{metrics[name]=Math.min(Number.MAX_SAFE_INTEGER,metrics[name]+by);};
function metricsSnapshot(){
  let peers=0,pending=0,locked=0;
  for(const r of rooms.values()){
    peers+=r.peers.size;pending+=r.pendingJoins;
    if(r.pinFailures.until>now()&&r.pinFailures.count>=PIN_FAILURE_LIMIT)locked++;
  }
  const memory=process.memoryUsage();
  const p95=loopDelay.percentile(95)/1e6;
  return {schema:1,uptimeSeconds:Math.floor(process.uptime()),activeRooms:rooms.size,activePeers:peers,pendingJoins:pending,lockedRooms:locked,
    counters:{...metrics},meanResponseMs:metrics.completed?metrics.latencyMsTotal/metrics.completed:null,
    eventLoopP95Ms:loopDelay.count>0&&Number.isFinite(p95)?p95:null,rssBytes:memory.rss,heapUsedBytes:memory.heapUsed,
    alerts:{capacity:rooms.size>=MAX_ROOMS,roomPinLock:locked>0,eventLoopDelay:loopDelay.count>0&&p95>100},
    topology:'single-instance-in-memory'};
}

if (!ORIGIN.startsWith('https://') || new URL(ORIGIN).origin !== ORIGIN ||
    ENROLLMENT_KEY.length < 32) {
  throw Error('PUBLIC_ORIGIN must be an exact HTTPS origin; CZ_ENROLLMENT_KEY must be >=32 chars');
}
if (!!TURN_SECRET !== !!TURN_URLS.length) {
  throw Error('TURN_AUTH_SECRET and TURN_URLS must be configured together');
}
if (TURN_URLS.some(x => !/^turns?:[^/\s]+$/i.test(x))) throw Error('Invalid TURN_URLS');
if (!!CF_TURN_KEY_ID !== !!CF_TURN_API_TOKEN || (CF_TURN && TURN_SECRET)) {
  throw Error('Configure exactly one complete TURN provider: coturn OR Cloudflare');
}
if(CF_TURN && (!/^[a-zA-Z0-9_-]{8,128}$/.test(CF_TURN_KEY_ID)||
  CF_TURN_API_TOKEN.length<24))throw Error('Cloudflare TURN key malformed');

const same = (a,b) => {
  const left = crypto.createHash('sha256').update(String(a||'')).digest();
  const right = crypto.createHash('sha256').update(String(b||'')).digest();
  return crypto.timingSafeEqual(left,right);
};
const headers = {
  'Content-Type':'application/json; charset=utf-8',
  'Cache-Control':'no-store, max-age=0',
  'X-Content-Type-Options':'nosniff',
  'Referrer-Policy':'no-referrer',
  'X-Frame-Options':'DENY'
};
function reply(res,status,payload){
  res.writeHead(status,headers);
  res.end(JSON.stringify(payload));
}
function fail(status,message){const error=new Error(message);error.status=status;throw error;}
function bearer(req){
  const header = String(req.headers.authorization || '');
  return /^Bearer [a-zA-Z0-9_-]{32,160}$/.test(header) ? header.slice(7) : '';
}
function checkOrigin(req){
  // Browsers carry Origin on requests that mutate state; do not authorize
  // cross-origin posting even if a token is accidentally exposed.
  const origin=req.headers.origin;
  if (origin && origin!==ORIGIN) fail(403,'Origen no permitido');
}
function ip(req){
  // Enable only when the edge overwrites X-Real-IP and denies direct access.
  const real=process.env.TRUST_PROXY_CLIENT_IP==='1'?req.headers['x-real-ip']:'';
  const raw=String(real||req.socket.remoteAddress||'').trim();
  if(isIP(raw)===4)return raw;
  if(isIP(raw)!==6)return 'unknown';
  // WHATWG URL canonicalizes IPv6, including dotted IPv4-mapped addresses.
  const canonical=new URL('http://['+raw.split('%')[0]+']/').hostname.slice(1,-1);
  const halves=canonical.split('::');
  const left=halves[0]?halves[0].split(':'):[];
  const right=halves.length===2&&halves[1]?halves[1].split(':'):[];
  const words=(halves.length===2?left.concat(Array(8-left.length-right.length).fill('0'),right):left).map(x=>parseInt(x,16));
  if(words.length!==8)return 'unknown';
  if(words.slice(0,5).every(x=>x===0)&&words[5]===65535)
    return [words[6]>>>8,words[6]&255,words[7]>>>8,words[7]&255].join('.');
  return words.slice(0,4).map(x=>x.toString(16)).join(':')+'::/64';
}
function counter(req,scope,max,period,charge){
  let table=attempts.get(scope);
  if(!table){table=new Map();attempts.set(scope,table);}
  const time=now(), address=ip(req);
  let key='ip:'+address, old=table.get(key);
  if(old&&old.until<=time){table.delete(key);old=null;}
  if(!old&&table.size>=MAX_RATE_ENTRIES){
    for(const [id,entry] of table)if(entry.until<=time)table.delete(id);
    // Always retain a live overflow counter even if a direct slot becomes free.
  }
  const bucket='overflow:'+ (crypto.createHmac('sha256',RATE_SECRET).update(address).digest().readUInt32BE(0)%OVERFLOW_BUCKETS);
  const spill=table.get(bucket);
  if(!old&&(table.size>=MAX_RATE_ENTRIES||(spill&&spill.until>time))){
    key=bucket;old=spill&&spill.until>time?spill:null;
  }
  const current=old||{count:0,until:time+period};
  if(charge){current.count=Math.min(max+1,current.count+1);table.set(key,current);}
  return current.count;
}
function rateLimit(req,scope,max=8,period=60_000){
  if(counter(req,scope,max,period,true)>max)fail(429,'Demasiados intentos; vuelve más tarde');
}
function pinDigest(pin,key){
  return crypto.createHmac('sha256',key).update('cinema-pin-v1:'+pin).digest();
}
function roomPinBudget(r){
  const time=now();
  if(r.pinFailures.until<=time)r.pinFailures={count:0,until:0};
  return r.pinFailures;
}
async function body(req,max=16_384){
  if(String(req.headers['content-type']||'').split(';',1)[0].trim().toLowerCase()!=='application/json')fail(415,'Solo JSON');
  let size=0,chunks=[];
  for await(const chunk of req){
    size+=chunk.length;
    if(size>max)fail(413,'Solicitud demasiado grande');
    chunks.push(chunk);
  }
  let parsed;
  try{parsed=JSON.parse(Buffer.concat(chunks).toString('utf8'));}
  catch{fail(400,'JSON inválido');}
  if(!parsed||typeof parsed!=='object'||Array.isArray(parsed))fail(400,'Se requiere un objeto JSON');
  return parsed;
}
function roomById(id,allowHostResume=false){
  const r=rooms.get(id);
  if(!r || r.expires<now())fail(404,'Sala no disponible');
  if(r.hostSeen+180_000<now()){releaseRoom(id,r);fail(404,'Sala no disponible');}
  if(!allowHostResume&&r.hostSeen+45_000<now())fail(503,'Anfitrión desconectado');
  return r;
}
function owner(req,r){
  if(!same(bearer(req),r.owner))fail(403,'No autorizado');
}
function peer(req,r){
  const token=bearer(req);
  const entry=[...r.peers.values()].find(p=>same(token,p.token));
  if(!entry)fail(403,'Sesión de espectador no válida');
  if(entry.seen+PEER_TTL_MS<now()){releasePeer(r,entry);fail(403,'Sesión de espectador no válida');}
  entry.seen=now();
  return entry;
}
function addEvent(r,event){
  r.sequence++;
  r.events.push({seq:r.sequence,...event});
  if(r.events.length>1024)r.events.splice(0,r.events.length-1024);
}
async function iceServers(identity){
  const servers=STUN_URL?[{urls:[STUN_URL]}]:[];
  if(TURN_SECRET){
    // Longer than three-hour room lifetime, including negotiation and cleanup.
    const username=Math.floor(Date.now()/1000+14400)+':'+identity;
    const credential=crypto.createHmac('sha1',TURN_SECRET).update(username).digest('base64');
    servers.push({urls:TURN_URLS,username,credential});
  }
  if(CF_TURN){
    // The Cloudflare TURN key is NEVER sent to an Android or web client.
    let response,data;
    try{
      response=await fetch('https://rtc.live.cloudflare.com/v1/turn/keys/'+
        encodeURIComponent(CF_TURN_KEY_ID)+'/credentials/generate-ice-servers',{
          method:'POST',cache:'no-store',redirect:'error',
          headers:{Authorization:'Bearer '+CF_TURN_API_TOKEN,'Content-Type':'application/json'},
          body:JSON.stringify({ttl:14400}),signal:AbortSignal.timeout(6000)
        });
      if(!response.ok)fail(503,'Proveedor TURN no disponible');
      data=await response.json();
    }catch(e){
      if(e.status)throw e;
      fail(503,'Proveedor TURN temporalmente inaccesible');
    }
    const list=data&&data.iceServers;
    if(!Array.isArray(list)||list.length>6)fail(502,'Respuesta TURN inválida');
    const allowed=/^(?:stun:stun\.cloudflare\.com:3478|turn:turn\.cloudflare\.com:(?:3478\?transport=(?:udp|tcp)|80\?transport=tcp)|turns:turn\.cloudflare\.com:(?:443|5349)\?transport=tcp)$/;
    const out=[];
    for(const entry of list){
      if(!entry||!Array.isArray(entry.urls))continue;
      const urls=entry.urls.filter(url=>typeof url==='string'&&allowed.test(url));
      if(!urls.length)continue;
      const next={urls};
      if(entry.username!==undefined||entry.credential!==undefined){
        if(typeof entry.username!=='string'||entry.username.length<8||
           entry.username.length>150||typeof entry.credential!=='string'||
           entry.credential.length<16||entry.credential.length>256)
          fail(502,'Credenciales TURN inválidas');
        next.username=entry.username;next.credential=entry.credential;
      }
      out.push(next);
    }
    if(!out.some(entry=>entry.username&&entry.urls.some(u=>u.startsWith('turn'))))
      fail(502,'No se emitieron servidores TURN');
    return servers.concat(out);
  }
  return servers;
}
function trackTurn(r,servers){
  if(!CF_TURN)return '';
  const turn=servers.find(entry=>entry.username&&
    entry.urls.some(u=>u.startsWith('turn')));
  if(turn){r.turnUsers.add(turn.username);return turn.username;}
  return '';
}
// Bound retries and retain no identifiers in operational metrics. Expiry is
// the fallback when the external TURN provider cannot confirm revocation.
const revocations=new Set();
const MAX_REVOCATIONS=128;
function revokeTurn(username){
  if(!CF_TURN||!username||revocations.has(username))return;
  if(revocations.size>=MAX_REVOCATIONS){increment('turnRevokeExhausted');return;}
  revocations.add(username);
  async function attempt(number){
    try{
      const response=await fetch('https://rtc.live.cloudflare.com/v1/turn/keys/'+
        encodeURIComponent(CF_TURN_KEY_ID)+'/credentials/'+encodeURIComponent(username)+'/revoke',{
          method:'POST',redirect:'error',
          headers:{Authorization:'Bearer '+CF_TURN_API_TOKEN},
          signal:AbortSignal.timeout(5000)
        });
      if(response.ok||response.status===404){revocations.delete(username);return;}
      if(response.body)await response.body.cancel().catch(()=>{});
      throw Error('TURN revocation not confirmed');
    }catch{
      increment('turnRevokeFailures');
      if(number>=3){revocations.delete(username);increment('turnRevokeExhausted');return;}
      const timer=setTimeout(()=>attempt(number+1),number*1000);
      timer.unref();
    }
  }
  void attempt(1);
}
function releasePeer(r,p){
  r.peers.delete(p.id);
  if(p.turnUsername){r.turnUsers.delete(p.turnUsername);revokeTurn(p.turnUsername);}
  addEvent(r,{type:'leave',id:p.id});
}
function releaseRoom(id,r){
  rooms.delete(id);
  attempts.delete('join-all:'+id);attempts.delete('join-invalid:'+id);
  for(const username of r.turnUsers)revokeTurn(username);
  r.turnUsers.clear();
}
function prune(){
  for(const [id,r] of rooms){
    if(r.expires<now() || r.hostSeen+180_000<now()){
      releaseRoom(id,r);continue;
    }
    for(const [pid,p] of r.peers){
      if(p.seen+PEER_TTL_MS<now()){
        releasePeer(r,p);
      }
    }
  }
  for(const [scope,table] of attempts){
    for(const [id,entry] of table)if(entry.until<=now())table.delete(id);
    if(!table.size)attempts.delete(scope);
  }
}
const pruneTimer=setInterval(prune,15_000);pruneTimer.unref();

const remoteHtml = await readFile(new URL('./watch/index.html', import.meta.url));
const remoteJs = await readFile(new URL('./watch/viewer.js', import.meta.url));
const server=http.createServer(async(req,res)=>{
  const started=performance.now();
  increment('requests');
  res.once('finish',()=>{
    increment('completed');increment('latencyMsTotal',Math.max(0,performance.now()-started));
    if(res.statusCode>=500)increment('serverErrors');
    else if(res.statusCode>=400)increment('clientErrors');
    if(res.statusCode===429)increment('throttled');
  });
  try{
    checkOrigin(req);
    const url=new URL(req.url,'http://localhost');
    const p=url.pathname;
    if(req.method==='GET'&&p==='/api/update/android'){
      reply(res,200,updateManifest);return;
    }
    if(req.method==='GET'&&p==='/api/admin/metrics'){
      rateLimit(req,'metrics',12,60_000);
      if(!same(bearer(req),ENROLLMENT_KEY))fail(403,'No autorizado');
      reply(res,200,metricsSnapshot());return;
    }
    if(req.method==='GET'&&p==='/health'){
      reply(res,200,{ok:true,service:'cinema-zero-signal',turnConfigured:TURN_ENABLED,updateChannel:true,stableUpdateAvailable:updateManifest.available===true,protocolRevision:2,commit:deploymentCommit});return;
    }
    if(req.method==='GET'&& /^\/watch\/[a-f0-9]{40}$/.test(p)){
      res.writeHead(200,{'Content-Type':'text/html; charset=utf-8',
        'Cache-Control':'no-store','Referrer-Policy':'no-referrer',
        'Content-Security-Policy':"default-src 'none'; script-src 'self'; style-src 'self' 'unsafe-inline'; connect-src 'self' stun: turn: turns:; media-src 'self' blob:; img-src 'self' data:; base-uri 'none'; form-action 'self'; frame-ancestors 'none'",
        'X-Content-Type-Options':'nosniff'});
      res.end(remoteHtml);return;
    }
    if(req.method==='GET'&&p==='/watch/viewer.js'){
      res.writeHead(200,{'Content-Type':'text/javascript; charset=utf-8','Cache-Control':'no-store',
        'X-Content-Type-Options':'nosniff'});
      res.end(remoteJs);return;
    }
    if(req.method==='POST'&&p==='/api/rooms'){
      rateLimit(req,'create',5);
      if(!same(bearer(req),ENROLLMENT_KEY))fail(403,'Clave de administración inválida');
      if(rooms.size>=MAX_ROOMS)fail(429,'Capacidad de salas agotada');
      const id=random(20),ownerToken=random(32);
      const pin=String(crypto.randomInt(0,1_000_000)).padStart(6,'0');
      const pinKey=crypto.randomBytes(32);
      const r={id,owner:ownerToken,pinKey,pinDigest:pinDigest(pin,pinKey),pinFailures:{count:0,until:0},
        expires:now()+ROOM_TTL_MS,hostSeen:now(),sequence:0,events:[],peers:new Map(),
        pendingJoins:0,hostIcePromise:null,turnUsers:new Set(),chat:[],chatSeq:0,chatBudget:{until:0,count:0},hostChatAt:null};
      rooms.set(id,r);
      reply(res,201,{room:id,ownerToken,pin,watchUrl:ORIGIN+'/watch/'+id+'#pin='+pin,
        expiresAt:new Date(r.expires).toISOString(),turnConfigured:TURN_ENABLED});return;
    }
    const m=/^\/api\/rooms\/([a-f0-9]{40})(?:\/(.*))?$/.exec(p);
    if(!m)fail(404,'Ruta no encontrada');
    const id=m[1],action=m[2]||'';
    if(action==='join'&&req.method==='POST'){
      const r=roomById(id);
      // Four valid viewers can share one public IP. Do not interpret normal
      // Wi-Fi recovery as six wrong PIN attempts and block every guest.
      rateLimit(req,'join-all:'+id,48,60_000);
      const badScope='join-invalid:'+id;
      const checkPinLimit=()=>{
        if(roomPinBudget(r).count>=PIN_FAILURE_LIMIT||
           counter(req,badScope,6,60_000,false)>=6)
          fail(429,'Demasiados PIN incorrectos; inténtalo después');
      };
      checkPinLimit();
      const b=await body(req,256);
      if(rooms.get(id)!==r||r.expires<now()||r.hostSeen+45_000<now())fail(410,'Sala no disponible');
      // Requests may have passed the earlier check concurrently while reading their bodies.
      // No await occurs between this check, PIN verification and charging an invalid attempt.
      checkPinLimit();
      if(typeof b.pin!=='string'||!/^\d{6}$/.test(b.pin)||
         !crypto.timingSafeEqual(pinDigest(b.pin,r.pinKey),r.pinDigest)){
        const budget=roomPinBudget(r);
        if(!budget.count)budget.until=now()+PIN_FAILURE_WINDOW;
        budget.count++;
        increment('pinFailures');
        if(budget.count===PIN_FAILURE_LIMIT)increment('roomLocks');
        rateLimit(req,badScope,6,60_000);
        fail(403,'PIN incorrecto');
      }
      // If a refresh could not deliver guest/leave, replace only this tab's
      // authenticated peer; do not consume a second of the four viewer slots.
      const previous=typeof b.resumeToken==='string'&&/^[a-f0-9]{64}$/.test(b.resumeToken)?
        [...r.peers.values()].find(p=>same(b.resumeToken,p.token)):null;
      // Keep the old authenticated session until replacement credentials exist.
      // A replacement reserves its existing slot, not a second viewer slot.
      if(previous&&previous.replacing)fail(409,'Reconexión en curso');
      const replacing=[...r.peers.values()].filter(p=>p.replacing).length;
      if(!previous&&r.peers.size+r.pendingJoins-replacing>=MAX_PEERS)fail(409,'Sala completa');
      if(previous)previous.replacing=true;
      r.pendingJoins++;
      try{
        const peerId='r'+random(12),token=random(32);
        const availableIce=await iceServers(peerId);
        const turnUsername=trackTurn(r,availableIce);
        // The room may have been closed while an external TURN call was pending.
        if(rooms.get(id)!==r || r.expires<now() || r.hostSeen+45_000<now() ||
           (previous&&r.peers.get(previous.id)!==previous)){
          if(turnUsername){r.turnUsers.delete(turnUsername);revokeTurn(turnUsername);}
          fail(410,'Sala o sesión cerrada durante la negociación');
        }
        if(previous)releasePeer(r,previous);
        r.peers.set(peerId,{id:peerId,token,seen:now(),answer:'',candidates:[],iceKeys:new Set(),iceSeq:0,iceDelivered:0,iceAck:0,offer:false,offerSdp:'',guestIceKeys:new Set(),iceCount:0,error:'',turnUsername});
        reply(res,200,{peerId,token,iceServers:availableIce,turnConfigured:TURN_ENABLED});return;
      }finally{
        if(previous)previous.replacing=false;
        r.pendingJoins--;
      }
    }
    // An authenticated host may resume after 45s offline (before room expiry).
    // Guests remain blocked until the host has confirmed its presence again.
    const r=roomById(id,action.startsWith('host'));
    // Chat stays in the authenticated ephemeral room, independent of SDP/ICE.
    if((action==='guest/chat'||action==='host/chat')&&req.method==='POST'){
      const host=action==='host/chat';let viewer=null;
      if(host){owner(req,r);r.hostSeen=now();}else viewer=peer(req,r);
      const data=await body(req,2048);
      if(rooms.get(id)!==r||r.expires<now()||(!host&&(r.hostSeen+45000<now()||r.peers.get(viewer.id)!==viewer)))fail(410,'Sesión cerrada');
      const message=typeof data.text==='string'?data.text.trim():'';
      if(!message||Array.from(message).length>160||/[\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]/u.test(message))fail(400,'Mensaje inválido');
      const at=now(),last=host?r.hostChatAt:viewer.chatAt;
      if(Number.isFinite(last)&&at-last<1200)fail(429,'Espera un momento antes de escribir');
      if(r.chatBudget.until<=at)r.chatBudget={until:at+60000,count:0};
      if(r.chatBudget.count>=80)fail(429,'Chat temporalmente ocupado');
      r.chatBudget.count++;
      if(host)r.hostChatAt=at;else viewer.chatAt=at;
      r.chat.push({seq:++r.chatSeq,name:host?'Anfitrión':'Invitado '+viewer.id.slice(-4),text:message,at});
      if(r.chat.length>64)r.chat.shift();
      reply(res,200,{ok:true,chat:r.chat});return;
    }
    if(action==='host/events'&&req.method==='GET'){
      owner(req,r);r.hostSeen=now();
      const since=Math.max(0,Number(url.searchParams.get('since'))||0);
      const first=r.events.length?r.events[0].seq:r.sequence+1;
      reply(res,200,{seq:r.sequence,reset:since<first-1,
        events:r.events.filter(e=>e.seq>since).slice(0,16),
        peers:[...r.peers.keys()],chat:r.chat,
        pinAccessLimitedUntil:roomPinBudget(r).count>=PIN_FAILURE_LIMIT?r.pinFailures.until:null});return;
    }
    if(action==='host/peer'&&req.method==='POST'){
      owner(req,r);r.hostSeen=now();
      const b=await body(req,80_000);
      if(typeof b.id!=='string'||!/^[a-zA-Z0-9_-]{12,64}$/.test(b.id))fail(400,'Peer inválido');
      const target=r.peers.get(b.id);
      if(!target)fail(404,'Peer caducado');
      // Validate the entire request before mutating peer state. An identical
      // answer or ICE batch may be retried after losing the HTTP response.
      if(Object.hasOwn(b,'answer')){
        if(!target.offer||!validAnswer(b.answer,target.offerSdp))fail(400,'Respuesta SDP inválida');
        if(target.answer&&target.answer!==b.answer)fail(409,'Respuesta SDP ya establecida');
      }
      if(Object.hasOwn(b,'error')&&(typeof b.error!=='string'||!b.error.length||b.error.length>=160))
        fail(400,'Error de señalización inválido');
      if(Object.hasOwn(b,'candidates')&&!Array.isArray(b.candidates))fail(400,'Lote ICE inválido');
      const additions=new Map();
      if(Array.isArray(b.candidates)){
        if(b.candidates.length>32)fail(413,'Demasiados candidatos');
        for(const c of b.candidates){
          if(!c||typeof c!=='object'||Array.isArray(c)||!Number.isInteger(c.line)||c.line<0||c.line>32||
             typeof c.mid!=='string'||c.mid.length>16||
             typeof c.data!=='string'||!c.data.length||c.data.length>4000||
             !/^[A-Za-z0-9+/]+={0,2}$/.test(c.data))fail(400,'ICE no válido');
          const decoded=Buffer.from(c.data,'base64');
          if(decoded.toString('base64')!==c.data||!validCandidate(decoded.toString('utf8')))fail(400,'ICE no válido');
          const description=b.answer||target.answer||target.offerSdp;
          if(description&&!candidateMatches(description,c.line,c.mid))fail(400,'ICE no corresponde al SDP');
          const key=candidateKey(c);
          if(!target.iceKeys.has(key))additions.set(key,{line:c.line,mid:c.mid,data:c.data});
        }
      }
      if(target.iceKeys.size+additions.size>MAX_HOST_ICE)fail(429,'Límite ICE del anfitrión alcanzado');
      if(rooms.get(id)!==r||r.expires<now()||r.peers.get(b.id)!==target)fail(410,'Sala cerrada durante la solicitud');
      if(Object.hasOwn(b,'answer'))target.answer=b.answer;
      if(Object.hasOwn(b,'error'))target.error=b.error;
      for(const [key,candidate] of additions){
        target.iceKeys.add(key);
        target.candidates.push({...candidate,seq:++target.iceSeq});
      }
      reply(res,200,{ok:true});return;
    }
    if(action==='host/turn'&&req.method==='GET'){
      owner(req,r);r.hostSeen=now();
      // Reuse a single four-hour TURN grant during this three-hour room.
      // Concurrent requests share the same Promise and do not mint extra grants.
      if(!r.hostIcePromise){
        r.hostIcePromise=iceServers('host'+id.slice(0,12)).then(servers=>{
          if(rooms.get(id)!==r || r.expires<now()){
            const turn=servers.find(entry=>entry.username&&
              entry.urls.some(u=>u.startsWith('turn')));
            if(turn&&CF_TURN)revokeTurn(turn.username);
            fail(410,'Sala cerrada durante la negociación');
          }
          trackTurn(r,servers);
          return servers;
        }).catch(error=>{r.hostIcePromise=null;throw error;});
      }
      const availableIce=await r.hostIcePromise;
      if(rooms.get(id)!==r||r.expires<now())fail(410,'Sala cerrada durante la negociación');
      reply(res,200,{iceServers:availableIce,turnConfigured:TURN_ENABLED});return;
    }
    if(action==='host'&&req.method==='DELETE'){
      owner(req,r);releaseRoom(id,r);reply(res,200,{closed:true});return;
    }
    if(action==='guest/offer'&&req.method==='POST'){
      const v=peer(req,r);const b=await body(req,40_000);
      if(rooms.get(id)!==r||r.expires<now()||r.peers.get(v.id)!==v)fail(403,'Sesión de espectador no válida');
      if(r.hostSeen+45_000<now())fail(503,'Anfitrión desconectado');
      if(!validOffer(b.sdp))fail(400,'Oferta SDP inválida');
      if(v.offer){
        if(v.offerSdp!==b.sdp)fail(409,'Oferta SDP ya establecida');
        reply(res,200,{ok:true});return;
      }
      v.offer=true;v.offerSdp=b.sdp;addEvent(r,{type:'offer',id:v.id,sdp:b.sdp});
      reply(res,200,{ok:true});return;
    }
    if(action==='guest/candidate'&&req.method==='POST'){
      const v=peer(req,r);if(!v.offer)fail(409,'ICE antes de oferta');
      const b=await body(req,4_000);
      if(rooms.get(id)!==r||r.expires<now()||r.peers.get(v.id)!==v)fail(403,'Sesión de espectador no válida');
      if(r.hostSeen+45_000<now())fail(503,'Anfitrión desconectado');
      if(!validCandidate(b.candidate)||!Number.isInteger(b.line)||b.line<0||b.line>32||
         typeof b.mid!=='string'||b.mid.length>16||!candidateMatches(v.offerSdp,b.line,b.mid))fail(400,'ICE inválido');
      const key=candidateKey({line:b.line,mid:b.mid,data:b.candidate});
      if(v.guestIceKeys.has(key)){reply(res,200,{ok:true});return;}
      if(v.iceCount>=128)fail(429,'Límite ICE del espectador alcanzado');
      v.guestIceKeys.add(key);v.iceCount++;
      addEvent(r,{type:'ice',id:v.id,mid:b.mid,line:b.line,candidate:b.candidate});
      reply(res,200,{ok:true});return;
    }
    if(action==='guest/poll'&&req.method==='GET'){
      const v=peer(req,r);
      const ackValues=url.searchParams.getAll('iceAck');
      if(ackValues.length){
        const raw=ackValues[0];
        if(ackValues.length!==1||!/^(0|[1-9][0-9]{0,2})$/.test(raw)||Number(raw)>v.iceDelivered)
          fail(400,'Confirmación ICE inválida');
        const ack=Number(raw);
        if(ack>v.iceAck){
          v.iceAck=ack;
          v.candidates=v.candidates.filter(c=>c.seq>ack);
        }
      }
      // Never consume a candidate on GET. Only an authenticated cumulative
      // acknowledgement of a previously delivered sequence retires entries.
      const candidates=v.candidates.slice(0,32);
      if(candidates.length)v.iceDelivered=Math.max(v.iceDelivered,candidates.at(-1).seq);
      reply(res,200,{active:true,answer:v.answer,candidates,error:v.error,chat:r.chat,viewers:r.peers.size});return;
    }
    if(action==='guest/leave'&&req.method==='POST'){
      const v=peer(req,r);releasePeer(r,v);
      reply(res,200,{ok:true});return;
    }
    fail(404,'Ruta no encontrada');
  }catch(e){
    if(res.destroyed||res.writableEnded)return;
    if(res.headersSent){res.destroy();return;}
    reply(res,e.status||500,{error:e.status?e.message:'Error interno'});
  }
});
server.once('close',()=>{
  clearInterval(pruneTimer);
  loopDelay.disable();
  for(const [id,r] of rooms)releaseRoom(id,r);
  attempts.clear();
});
server.requestTimeout=12_000;
server.headersTimeout=10_000;
// Local capacity fixtures may opt into loopback; deployed brokers retain the default bind.
server.listen(PORT,process.env.CZ_BIND_LOOPBACK==='1'?'127.0.0.1':'0.0.0.0',()=>console.log('CINEMA ZERO signaling listening on',PORT));
export { server };
