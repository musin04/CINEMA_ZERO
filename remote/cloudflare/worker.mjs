import {DurableObject} from 'cloudflare:workers';
import {createHmac,randomBytes,timingSafeEqual} from 'node:crypto';
import {createBroker,clientNetwork} from '../broker.mjs';
import {RoomStorage,durableSql,stateKey,tokenDigest,validRoomId,validCreationKey} from '../room-storage.mjs';
import {brokerResponse} from './http.mjs';

const root='/api/rooms';
const matchRoom=/^\/api\/rooms\/([0-9a-f]{40})(?:\/(.*))?$/;
const error=(status,message)=>Response.json({error:message},{status,headers:{'Cache-Control':'no-store','X-Content-Type-Options':'nosniff'}});
const gate=env=>env.GATE.getByName('admission-v1');
const publicOrigin=env=>env.PUBLIC_ORIGIN||'';
const validAdmin=(req,key)=>key?.length>=32&&timingSafeEqual(Buffer.from(tokenDigest(req.headers.get('authorization'))),Buffer.from(tokenDigest('Bearer '+key)));

export default {
  async fetch(request,env){
    const url=new URL(request.url),path=url.pathname,origin=publicOrigin(env,request);
    if(url.protocol!=='https:'&&!['127.0.0.1','[::1]','localhost'].includes(url.hostname)){
      return error(403,'Se requiere HTTPS');
    }
    if(!env.CZ_ENROLLMENT_KEY||!env.CZ_STATE_SECRET||!origin.startsWith('https://'))return error(503,'Broker sin configurar');
    if(request.headers.has('origin')&&request.headers.get('origin')!==origin)return error(403,'Origen no permitido');
    const key=stateKey(env);
    const address=request.headers.get('cf-connecting-ip')||'unknown';
    let id;
    if(path===root&&request.method==='POST'){
      if(!validAdmin(request,env.CZ_ENROLLMENT_KEY))return error(403,'Clave de administración inválida');
      const bucket=createHmac('sha256',key).update(clientNetwork(address)).digest('hex').slice(0,24);
      const nonce=request.headers.get('idempotency-key');
      if(nonce!==null&&!validCreationKey(nonce))return error(400,'Identificador de creación inválido');
      id=await gate(env).admit(bucket,nonce?tokenDigest(nonce):'');
      if(!id)return error(429,'Demasiadas creaciones');
    }else if(path.startsWith(root+'/')){
      id=matchRoom.exec(path)?.[1];
      if(!id||!validRoomId(key,id))return error(404,'Sala no disponible');
      if(matchRoom.exec(path)?.[2]?.startsWith('admin/')&&!validAdmin(request,env.CZ_MIGRATION_KEY))return error(403,'No autorizado');
    }else{
      if(path==='/api/admin/metrics'&&request.method==='GET'){
        if(!validAdmin(request,env.CZ_ENROLLMENT_KEY))return error(403,'No autorizado');
        return Response.json(await gate(env).metrics(),{headers:{'Cache-Control':'no-store'}});
      }
      let html,js;
      if(request.method==='GET'&&(path==='/watch/viewer.js'||/^\/watch\/[a-f0-9]{40}$/.test(path))){
        const script=path==='/watch/viewer.js';
        const asset=await env.ASSETS.fetch(new URL(script?'/viewer.js':'/index.html',url));
        if(!asset.ok)return error(503,'Recurso temporalmente no disponible');
        if(script)js=asset.body;else html=asset.body;
      }
      return brokerResponse(createBroker({...env,PUBLIC_ORIGIN:origin},{store:{key},html,js}),request,address);
    }
    // Replace both private headers at the only Internet-facing entry point.
    const forwarded=new Request(request);
    forwarded.headers.set('x-cinema-room',id);
    forwarded.headers.set('x-cinema-network',address);
    forwarded.headers.delete('x-real-ip');
    return env.ROOMS.getByName(id).fetch(forwarded);
  }
};

export class CinemaGate extends DurableObject{
  constructor(ctx,env){
    super(ctx,env);
    this.store=new RoomStorage(durableSql(ctx.storage),stateKey(env));
    this.store.sql.exec('CREATE TABLE IF NOT EXISTS admission (bucket TEXT PRIMARY KEY, until INTEGER NOT NULL, count INTEGER NOT NULL)');
    this.store.sql.exec('CREATE INDEX IF NOT EXISTS admission_expiry ON admission(until)');
  }
  async admit(bucket,proof){
    const now=Date.now(),sql=this.store.sql;
    const allowed=sql.transaction(()=>{
      sql.exec('DELETE FROM admission WHERE until<=?',now);
      const row=sql.rows('SELECT count FROM admission WHERE bucket=?',bucket)[0];
      if(row&&row.count>=5)return false;
      sql.exec('INSERT INTO admission VALUES (?,?,1) ON CONFLICT(bucket) DO UPDATE SET count=count+1',bucket,now+60000);
      return true;
    });
    if(!allowed)return null;
    const room=this.store.routeCreation(proof,now);
    await this.schedule();return room;
  }
  async reserve(id){
    try{this.store.reserveRelay(id,this.env,Date.now());}
    catch(e){if(e.status===429)return false;throw e;}
    await this.schedule();return true;
  }
  metrics(){
    return {schema:1,topology:'durable-object-per-room',creationNetworksLastMinute:this.store.sql.rows('SELECT COUNT(*) AS n FROM admission WHERE until>?',Date.now())[0].n};
  }
  async schedule(){if(await this.ctx.storage.getAlarm()===null)await this.ctx.storage.setAlarm(Date.now()+86400000);}
  alarm(){this.store.sweep(Date.now());this.store.sql.exec('DELETE FROM admission WHERE until<=?',Date.now());}
}

export class CinemaRoom extends DurableObject{
  constructor(ctx,env){
    super(ctx,env);
    this.ctx.setWebSocketAutoResponse(new WebSocketRequestResponsePair('ping','pong'));
  }
  init(id,origin){
    if(this.broker)return;
    this.store=new RoomStorage(durableSql(this.ctx.storage),stateKey(this.env));
    this.store.sql.exec('CREATE TABLE IF NOT EXISTS tickets (actor TEXT PRIMARY KEY, digest TEXT NOT NULL UNIQUE, role TEXT NOT NULL, proof TEXT NOT NULL, expires INTEGER NOT NULL)');
    this.id=id;
    this.broker=createBroker({...this.env,TRUST_PROXY_CLIENT_IP:'0',PUBLIC_ORIGIN:origin},{
      store:this.store,creationId:id,topology:'durable-object-per-room',
      background:promise=>this.ctx.waitUntil(promise),
      reserveRelay:async room=>{if(!await gate(this.env).reserve(room))throw Object.assign(Error('Presupuesto de relé agotado'),{status:429});},
      ticket:(role,actor,proof)=>{
        const ticket=randomBytes(32).toString('hex');
        this.store.sql.exec('INSERT OR REPLACE INTO tickets VALUES (?,?,?,?,?)',actor,tokenDigest(ticket),role,proof,Date.now()+30000);
        return ticket;
      },
      wake:room=>{for(const socket of this.ctx.getWebSockets())this.notify(socket,room.revision);},
      closed:()=>{this.store.sql.exec('DELETE FROM tickets');for(const ws of this.ctx.getWebSockets())ws.close(1000,'Sala cerrada');}
    });
  }
  async fetch(request){
    const id=request.headers.get('x-cinema-room');
    const path=new URL(request.url).pathname,action=matchRoom.exec(path)?.[2];
    if(!this.broker&&!(request.method==='POST'&&(path===root||action==='admin/transfer'))&&
       ![...this.ctx.storage.sql.exec("SELECT 1 FROM sqlite_schema WHERE name='rooms'")].length)return error(404,'Sala no disponible');
    this.init(id,publicOrigin(this.env));
    if(action==='host/socket'||action==='guest/socket')return this.upgrade(request,action.split('/')[0]);
    const response=await brokerResponse(this.broker,request,request.headers.get('x-cinema-network'));
    await this.schedule();
    return response;
  }
  async schedule(){
    const room=this.broker.loadRoom(this.id);
    if(!room){
      const until=this.store.closedUntil(this.id);
      if(until>Date.now()){
        if(this.nextAlarm!==until){await this.ctx.storage.setAlarm(until);this.nextAlarm=until;}
        return;
      }
      await this.ctx.blockConcurrencyWhile(async()=>{
        if(!this.store||this.store.count())return;
        for(const ws of this.ctx.getWebSockets())try{ws.close(1000,'Sala cerrada');}catch{}
        await this.ctx.storage.deleteAlarm();await this.ctx.storage.deleteAll();
        this.broker=null;this.store=null;this.nextAlarm=null;
      });
      return;
    }
    const now=Date.now();
    let due=room.expires;
    for(const peer of room.frozen?[]:room.peers.values()){
      if(peer.signalUntil>now)due=Math.min(due,peer.signalUntil);
      due=Math.min(due,Math.max(now+1000,peer.seen+60001));
    }
    if(this.nextAlarm===undefined)this.nextAlarm=await this.ctx.storage.getAlarm();
    if(!this.nextAlarm||due<this.nextAlarm){this.nextAlarm=due;await this.ctx.storage.setAlarm(due);}
  }
  async alarm(){
    if(![...this.ctx.storage.sql.exec("SELECT 1 FROM sqlite_schema WHERE name='rooms'")].length)return;
    const row=[...this.ctx.storage.sql.exec('SELECT id FROM rooms LIMIT 1')][0];
    this.nextAlarm=null;
    if(!row){
      const {until}=this.ctx.storage.sql.exec('SELECT MAX(expires) AS until FROM closed_creations').one();
      if(until>Date.now()){await this.ctx.storage.setAlarm(until);this.nextAlarm=until;return;}
      await this.ctx.storage.deleteAll();this.store=null;this.broker=null;return;
    }
    this.init(row.id,publicOrigin(this.env));
    this.broker.loadRoom(row.id);
    this.store.sql.exec('DELETE FROM tickets WHERE expires<=?',Date.now());
    this.broker.prune();
    await this.schedule();
  }
  upgrade(request,role){
    if(request.method!=='GET'||request.headers.get('upgrade')?.toLowerCase()!=='websocket')return error(426,'WebSocket requerido');
    const protocols=(request.headers.get('sec-websocket-protocol')||'').split(',').map(p=>p.trim());
    if(protocols.length!==2||protocols[0]!=='cinema.v1'||!/^ticket\.[0-9a-f]{64}$/.test(protocols[1]))return error(403,'Autorización no válida');
    const ticket=this.store.sql.rows('DELETE FROM tickets WHERE digest=? AND role=? AND expires>? RETURNING actor,proof',tokenDigest(protocols[1].slice(7)),role,Date.now())[0];
    if(!ticket||!this.broker.authenticateSocket(this.id,role,ticket.proof))return error(403,'Sesión caducada');
    for(const previous of this.ctx.getWebSockets(ticket.actor))previous.close(1000,'Sesión reanudada');
    const {0:client,1:server}=new WebSocketPair();
    this.ctx.acceptWebSocket(server,[ticket.actor]);
    server.serializeAttachment({id:this.id,origin:publicOrigin(this.env,request),role,proof:ticket.proof,sent:-1,ack:-1});
    this.notify(server,this.broker.loadRoom(this.id).revision);
    return new Response(null,{status:101,webSocket:client,headers:{'Sec-WebSocket-Protocol':'cinema.v1'}});
  }
  notify(socket,revision){
    try{
      const state=socket.deserializeAttachment();
      if(!state||!this.broker.authenticateSocket(this.id,state.role,state.proof)){socket.close(1008,'Sesión caducada');return;}
      if(state.ack!==state.sent||revision<=state.sent)return;
      socket.send(JSON.stringify({revision}));
      state.sent=revision;socket.serializeAttachment(state);
    }catch{try{socket.close(1011,'Reconexión necesaria');}catch{}}
  }
  webSocketMessage(socket,message){
    const state=socket.deserializeAttachment();
    if(!state||typeof message!=='string'||message.length>80){socket.close(1008,'Confirmación inválida');return;}
    let ack;try{ack=JSON.parse(message).ack;}catch{}
    if(!Number.isSafeInteger(ack)||ack!==state.sent){socket.close(1008,'Secuencia inválida');return;}
    this.init(state.id,state.origin);
    state.ack=ack;socket.serializeAttachment(state);
    this.notify(socket,this.broker.loadRoom(state.id)?.revision??0);
  }
  webSocketClose(socket,code){try{socket.close(code===1000?1000:1001);}catch{}}
  webSocketError(socket){try{socket.close(1011);}catch{}}
}
