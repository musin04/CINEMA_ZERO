'use strict';
const room = location.pathname.split('/').pop();
const base = '/api/rooms/' + room;
const element = id => document.getElementById(id);
const info = element('status'),video=element('video'),stage=element('stage');
let rotation=0,receiverAudio=null;
let viewerToken='',peer=null,peerId='',timer=null,audioCtx=null,audioAt=0;
let remoteReady=false,pending=[],seenAnswer=false,closed=false;
let remoteIceAck=0;
let iceQueue=[],iceSending=false,pollBusy=false;
const signalingRequests=new Set();
let iceFailures=0,nextIceAt=0;
let connecting=false,recovering=false,connectionEpoch=0,lastRecoveryAt=0,recoveryTimer=null;
let peerCreatedAt=0,suppressAutoResume=false,retryNotBefore=0;
let soundRequested=false, soundAuthorizedInTab=false;
let pollFailures=0,nextPollAt=0;
let remoteChatRevision=0,remoteChatFingerprint='',remoteChatBusy=false;
let relayDiagnostic=false,turnAvailable=false,metricsBusy=false;
let wakeChannel=null,canRestart=false,restartIceInPlace=null,renewAt=0,usageAt=0,reportedBytes=0;
let observedRelayBytes=0,relayPairs=new Map();

// A tab can restore its private PIN after refresh. This is intentionally
// sessionStorage: a newly opened tab has no remembered access.
const resumeKey='cz_remote_pin_'+room,peerKey='cz_remote_session_'+room;
function tabPin(){
  try{const pin=window.sessionStorage?.getItem(resumeKey)||'';
    return /^\d{6}$/.test(pin)?pin:'';}catch{return '';}
}
function keepTabPin(pin){try{window.sessionStorage?.setItem(resumeKey,pin);}catch{}}
function storedPeerToken(){
  try{const token=window.sessionStorage?.getItem(peerKey)||'';
    return /^[a-f0-9]{64}$/.test(token)?token:'';}catch{return '';}
}
function rememberPeerToken(token){
  try{if(/^[a-f0-9]{64}$/.test(token))window.sessionStorage?.setItem(peerKey,token);}catch{}
}
function clearTabPin(){
  try{window.sessionStorage?.removeItem(resumeKey);
    window.sessionStorage?.removeItem(peerKey);}catch{}
}
async function revokeSessionToken(token){
  if(!token)return;
  try{await fetch(base+'/guest/leave',{method:'POST',headers:{Authorization:'Bearer '+token},
    cache:'no-store',credentials:'omit',keepalive:true});}catch{}
}
function queueRecovery(delay=4200){
  if(recoveryTimer!==null)clearTimeout(recoveryTimer);
  recoveryTimer=setTimeout(()=>{recoveryTimer=null;maybeRecover();},
    Math.max(delay,retryNotBefore-Date.now()));
}
// A failed signaling path and a failed media path are separate conditions.
// Never tear down a working stream solely because its signaling request failed.
function negotiationTimedOut(state,age,hidden){
  return !hidden&&['new','connecting'].includes(state)&&Number.isFinite(age)&&age>=35000;
}
function signalingBackoff(failures,status){
  if(status===429)return 60000;
  return Math.min(8000,1000*Math.pow(2,Math.max(0,Math.min(3,failures-1))));
}
function pcmVolume(volume){
  return Number.isFinite(volume)?Math.max(0,Math.min(1,volume)):1;
}
function missingVideoTooLong(){
  const bad=!video.srcObject||
    (typeof video.readyState==='number'&&video.readyState<2&&video.paused!==true);
  return bad&&Date.now()-peerCreatedAt>25000;
}
function maybeRecover(){
  if(document.hidden===true||connecting||recovering||suppressAutoResume)return;
  const now=Date.now();
  if(peer&&peer.connectionState==='connected'&&!missingVideoTooLong()){
    // A live peer must never renegotiate just because the browser was hidden.
    video.play().catch(()=>{});return;
  }
  if(peer&&!['failed','disconnected','closed'].includes(peer.connectionState)&&
     now-peerCreatedAt<18000)return;
  const pin=tabPin();
  if(!pin)return;
  if(now<retryNotBefore){
    // Focus, visibility and online events must respect server rate limiting.
    if(recoveryTimer===null)queueRecovery(retryNotBefore-now);
    return;
  }
  if(now-lastRecoveryAt<12000){
    // Retry once the budget allows instead of getting stuck on a failed peer.
    if(recoveryTimer===null)recoveryTimer=setTimeout(()=>{
      recoveryTimer=null;maybeRecover();
    },12000-(now-lastRecoveryAt));
    return;
  }
  lastRecoveryAt=now;recovering=true;
  Promise.resolve().then(async()=>{
    if(suppressAutoResume||tabPin()!==pin)return;
    if(restartIceInPlace&&await restartIceInPlace())return;
    if(peer)disconnect(true,false,true);
    // Exit may have been tapped while the old peer was closing.
    if(suppressAutoResume||tabPin()!==pin)return;
    element('pin').value=pin;
    message('Recuperando el directo sin salir de la sala…');
    await connect(true);
  }).catch(error=>{
    message('No se pudo recuperar LIVE: '+String(error.message||error));
    if(!suppressAutoResume&&tabPin())queueRecovery(8000);
  }).finally(()=>{recovering=false;});
}

function message(s){if(info.textContent!==s)info.textContent=s;const gateStatus=element('gateStatus');if(gateStatus&&gateStatus.textContent!==s)gateStatus.textContent=s;}
/** Display rotation is local to this viewer: it never rotates the host's device. */
function updateVideoLayout(){
  const width=Number(video.videoWidth)||16,height=Number(video.videoHeight)||9;
  const swapped=rotation===90||rotation===270;
  const portrait=swapped?height<width:width<height;
  stage.classList.toggle('manual-rotate',rotation!==0);
  if(stage.style){
    stage.style.aspectRatio=swapped?height+'/'+width:width+'/'+height;
    const picture=element('remotePicture')||stage;
    const box=typeof picture.getBoundingClientRect==='function'?
      picture.getBoundingClientRect():{width:0,height:0};
    if(box.width>0&&box.height>0&&typeof stage.style.setProperty==='function'){
      stage.style.setProperty('--rotation',rotation+'deg');
      stage.style.setProperty('--rotated-width',(swapped?box.height:box.width)+'px');
      stage.style.setProperty('--rotated-height',(swapped?box.width:box.height)+'px');
    }
  }
  element('streamInfo').textContent=video.videoWidth&&video.videoHeight?
    video.videoWidth+' × '+video.videoHeight+' · '+(portrait?'Vertical':'Horizontal')+
    (rotation?' · Giro local '+rotation+'°':''):
    'Esperando fotogramas · puedes activar pantalla completa y giro manual';
}
function remoteChatOpen(open){
  const panel=element('remoteChat'),toggle=element('remoteFullChat');
  if(!panel||!toggle)return;
  if(open&&!viewerToken)return;
  const restore=!open&&panel.contains?.(document.activeElement);
  panel.hidden=!open;stage.classList.toggle('chat-open',open);
  if(restore)toggle.focus?.({preventScroll:true});
  toggle.setAttribute('aria-expanded',String(open));toggle.setAttribute('aria-label',open?'Cerrar conversación':'Abrir conversación');
  if(open){toggle.setAttribute('data-unread','false');const feed=element('remoteChatFeed');if(feed)feed.scrollTop=feed.scrollHeight;}
  updateVideoLayout();
}
function renderRemoteChat(messages){
  const feed=element('remoteChatFeed'),panel=element('remoteChat');
  if(!feed||!Array.isArray(messages))return;
  const safe=messages.slice(-64).filter(m=>m&&Number.isSafeInteger(m.seq)&&m.seq>0&&typeof m.name==='string'&&typeof m.text==='string');
  const latest=safe.length?safe.at(-1).seq:0;
  if(latest<remoteChatRevision)return;
  if(latest>remoteChatRevision&&panel?.hidden)element('remoteFullChat')?.setAttribute('data-unread','true');
  remoteChatRevision=latest;
  const fingerprint=JSON.stringify(safe);if(fingerprint===remoteChatFingerprint)return;remoteChatFingerprint=fingerprint;
  const near=feed.scrollHeight-feed.scrollTop-feed.clientHeight<60,previous=feed.scrollTop||0;
  const frame=feed.getBoundingClientRect?.(),surviving=new Set(safe.map(m=>String(m.seq)));
  const anchor=!near&&frame?Array.from(feed.children||[]).find(row=>surviving.has(row.getAttribute?.('data-seq'))&&row.getBoundingClientRect?.().bottom>frame.top+1):null;
  const anchorId=anchor?.getAttribute('data-seq'),before=anchor?.getBoundingClientRect().top;
  const rows=safe.map(m=>{const row=document.createElement('p'),name=document.createElement('strong'),msg=document.createElement('span');row.setAttribute('data-seq',String(m.seq));name.textContent=m.name.slice(0,40);msg.textContent=m.text.slice(0,320);row.append(name,msg);return row;});
  feed.replaceChildren(...rows);
  const next=anchorId?rows.find(row=>row.getAttribute('data-seq')===anchorId):null;
  const after=next?.getBoundingClientRect?.().top;
  feed.scrollTop=near?feed.scrollHeight:next&&Number.isFinite(before)&&Number.isFinite(after)?Math.max(0,feed.scrollTop+after-before):previous;
}
async function sendRemoteChat(event){
  event.preventDefault();
  const input=element('remoteChatText'),button=element('remoteChatSend'),status=element('remoteChatStatus');
  const draft=input.value,text=draft.trim(),epoch=connectionEpoch,token=viewerToken;
  if(!text||Array.from(text).length>160||!token||closed||remoteChatBusy)return;
  const current=()=>epoch===connectionEpoch&&token===viewerToken&&!closed;
  remoteChatBusy=true;button.disabled=true;status.textContent='Enviando…';
  try{
    if(input.cinemaDraft!==text||input.cinemaActor!==token){
      input.cinemaDraft=text;input.cinemaActor=token;input.cinemaRequest=globalThis.crypto?.randomUUID?.();
    }
    const response=await api('guest/chat',{method:'POST',authToken:token,body:{text,requestId:input.cinemaRequest}});
    if(!current())return;
    input.cinemaDraft=null;
    if(input.value===draft)input.value='';
    renderRemoteChat(response.chat);status.textContent='Mensaje enviado';
  }catch(e){if(current())status.textContent='No enviado. '+String(e.message||'Inténtalo de nuevo.');}
  finally{if(current()){remoteChatBusy=false;button.disabled=false;}}
}
function clearTheater(){
  stage.classList.remove('theater');
  if(document.body&&document.body.classList)document.body.classList.remove('remote-theater');
}
async function enterFullscreen(){
  clearTheater();
  if(stage.requestFullscreen){
    try{await stage.requestFullscreen();updateVideoLayout();return true;}catch{}
  }
  // CSS fullscreen preserves the chat when Safari only exposes video-only fullscreen.
  // Non-secure LAN / restricted browsers: CSS-only fullscreen fallback.
  stage.classList.add('theater');
  if(document.body&&document.body.classList)document.body.classList.add('remote-theater');
  updateVideoLayout();
  return false;
}
async function exitFullscreen(){
  if(document.fullscreenElement===stage&&document.exitFullscreen){
    try{await document.exitFullscreen();}catch{}
  }
  clearTheater();updateVideoLayout();
}
async function requestLandscape(){
  if(document.fullscreenElement!==stage&&!stage.classList.contains('theater'))
    await enterFullscreen();
  const orientation=window.screen&&window.screen.orientation;
  if(orientation&&typeof orientation.lock==='function'){
    try{
      await orientation.lock('landscape');
      message('Vista horizontal activada · la imagen se adapta al receptor.');
      updateVideoLayout();return;
    }catch{}
  }
  message('Este navegador no permite bloquear horizontal. Activa giro automático del móvil o usa Girar 90°.');
}
async function togglePip(){
  try{
    if(document.pictureInPictureElement===video&&document.exitPictureInPicture)
      await document.exitPictureInPicture();
    else if(document.pictureInPictureEnabled&&video.requestPictureInPicture&&video.srcObject)
      await video.requestPictureInPicture();
    else if(video.webkitSupportsPresentationMode&&
      video.webkitSupportsPresentationMode('picture-in-picture'))
      video.webkitSetPresentationMode('picture-in-picture');
    else message('La ventana flotante no está disponible en este navegador.');
  }catch{message('El navegador no ha permitido la ventana flotante.');}
}
function decodePcm(bytes) {
  if (video.paused || video.muted || pcmVolume(video.volume)===0 || !audioCtx || audioCtx.state!=='running' || !(bytes instanceof ArrayBuffer) ||
      !bytes.byteLength || bytes.byteLength>4096 || (bytes.byteLength&1))return;
  const now=audioCtx.currentTime,count=bytes.byteLength/2;
  const next=audioAt<now+0.02?now+0.08:audioAt;
  if(next+count/48000>now+0.25)return;
  const view=new DataView(bytes),buf=audioCtx.createBuffer(1,count,48000);
  const out=buf.getChannelData(0);
  const gain=pcmVolume(video.volume);
  for(let i=0;i<count;i++)out[i]=view.getInt16(2*i,true)/32768*gain;
  const source=audioCtx.createBufferSource();
  source.buffer=buf;source.connect(audioCtx.destination);
  source.onended=()=>{try{source.disconnect?.();}catch{}};
  try{source.start(next);audioAt=next+buf.duration;}catch{try{source.disconnect?.();}catch{}}
}
async function api(path,options={}) {
  // Pin the credentials at request creation. Old asynchronous responses must
  // never acquire the token of a newer PeerConnection.
  const auth=options.authToken===undefined?viewerToken:options.authToken;
  const controller=typeof AbortController==='function'?new AbortController():null;
  const deadline=controller?setTimeout(()=>controller.abort(),8500):null;
  if(controller&&path!=='join')signalingRequests.add(controller);
  try{
  const response=await fetch(base+'/'+path,{
    method:options.method||'GET',
    headers:{...(options.body?{'Content-Type':'application/json'}:{}),
      ...(auth?{'Authorization':'Bearer '+auth}:{})},
    body:options.body?JSON.stringify(options.body):undefined,
    cache:'no-store',credentials:'omit',redirect:'error',keepalive:!!options.keepalive,
    signal:controller?.signal||(typeof AbortSignal!=='undefined'&&AbortSignal.timeout?AbortSignal.timeout(8500):undefined)
  });
  let data;
  try{data=await response.json();}catch{
    const problem=Error('Respuesta de señalización incompleta');
    if(!response.ok)problem.status=response.status;
    throw problem;
  }
  if(!response.ok){
    const problem=Error(data?.error||'Error HTTP '+response.status);
    problem.status=response.status;
    throw problem;
  }
  if(!data||typeof data!=='object'||Array.isArray(data))throw Error('Respuesta de señalización inválida');
  if((path==='guest/candidate'||path==='guest/offer')&&data.ok!==true)
    throw Error('Confirmación de señalización ausente');
  return data;
  }finally{
    if(deadline!==null)clearTimeout(deadline);
    if(controller)signalingRequests.delete(controller);
  }
}
// Browsers may provide a MID without a numeric m-line index. Recover it from
// the installed offer rather than defaulting to the wrong media section.
function normalizeLocalIce(candidate,sdp){
  if(!candidate||typeof candidate.candidate!=='string'||!candidate.candidate.startsWith('candidate:')||candidate.candidate.length>2048)return null;
  const mid=typeof candidate.sdpMid==='string'?candidate.sdpMid:'';
  if(mid.length>16)return null;
  let line=candidate.sdpMLineIndex;
  if(line==null&&mid&&typeof sdp==='string'){
    let section=-1;
    for(const entry of sdp.split(/\r?\n/)){
      if(entry.startsWith('m='))section++;
      if(entry==='a=mid:'+mid&&section>=0){line=section;break;}
    }
  }
  if(!Number.isInteger(line)||line<0||line>32)return null;
  return {candidate:candidate.candidate,mid,line};
}
async function sendIce(candidate,epoch=connectionEpoch){
  if(closed||epoch!==connectionEpoch)return;
  const normalized=normalizeLocalIce(candidate,peer?.localDescription?.sdp);
  if(!normalized)return;
  if(canRestart)normalized.peerId=peerId;
  if(iceQueue.length>=128){
    message('ICE saturado: sal y vuelve a entrar para renegociar.');return;
  }
  iceQueue.push(normalized);
  await flushIce(epoch);
}
async function flushIce(epoch=connectionEpoch){
  if(iceSending||!remoteReady||closed||!viewerToken||epoch!==connectionEpoch||Date.now()<nextIceAt)return;
  const token=viewerToken,queue=iceQueue;
  iceSending=true;
  try{
    while(queue.length&&!closed&&remoteReady&&epoch===connectionEpoch){
      const candidate=queue[0];
      try{await api('guest/candidate',{method:'POST',body:candidate,authToken:token});}
      catch(e){
        if(epoch!==connectionEpoch)return;
        // A rejected candidate must not block every valid candidate behind it.
        if(e.status===400||e.status===413){queue.shift();continue;}
        iceFailures=Math.min(8,iceFailures+1);
        nextIceAt=Date.now()+signalingBackoff(iceFailures,e.status);
        message('Reintentando candidatos ICE: '+e.message);
        break;
      }
      if(epoch!==connectionEpoch)return;
      iceFailures=0;nextIceAt=0;queue.shift();
    }
  }finally{if(epoch===connectionEpoch)iceSending=false;}
}
// A local export contains only aggregate counters; no network addresses, identifiers or credentials.
function summarizeLiveStats(stats,videoQuality,intervalMs){
  const number=v=>Number.isFinite(v)&&v>=0?v:null;
  let pair=null,inbound=null;
  stats.forEach(item=>{
    if(item.type==='transport'&&item.selectedCandidatePairId)pair=stats.get(item.selectedCandidatePairId)||pair;
    if(item.type==='candidate-pair'&&item.selected&&item.state==='succeeded')pair=item;
    if(item.type==='inbound-rtp'&&(item.kind==='video'||item.mediaType==='video')&&
       (!inbound||(item.framesDecoded||0)>(inbound.framesDecoded||0)))inbound=item;
  });
  const a=pair&&stats.get(pair.localCandidateId),b=pair&&stats.get(pair.remoteCandidateId);
  const knownType=v=>['host','srflx','prflx','relay'].includes(v)?v:null;
  const local=knownType(a?.candidateType),remote=knownType(b?.candidateType);
  const route=local==='relay'||remote==='relay'?'relay':local&&remote?'direct':'unknown';
  return {route,rttMs:number(pair?.currentRoundTripTime*1000),jitterMs:number(inbound?.jitter*1000),
    framesPerSecond:number(inbound?.framesPerSecond),framesDecoded:number(inbound?.framesDecoded),
    framesDropped:number(inbound?.framesDropped),packetsReceived:number(inbound?.packetsReceived),
    packetsLost:number(inbound?.packetsLost),bytesReceived:number(inbound?.bytesReceived),
    width:number(inbound?.frameWidth),height:number(inbound?.frameHeight),
    totalVideoFrames:number(videoQuality?.totalVideoFrames),droppedVideoFrames:number(videoQuality?.droppedVideoFrames),
    intervalMs:number(intervalMs)};
}
function rtcConfig(registration,relayOnly){
  return {iceServers:registration.iceServers||[],...(relayOnly?{iceTransportPolicy:'relay'}:{})};
}
function livePacketLossPercent(before,after){
  const delta=key=>Number.isFinite(before[key])&&Number.isFinite(after[key])&&after[key]>=before[key]?after[key]-before[key]:null;
  const lost=delta('packetsLost'),received=delta('packetsReceived');
  if(lost===null||received===null||lost+received===0)return null;
  return lost*100/(lost+received);
}
async function exportLiveMetrics(){
  if(metricsBusy||!peer||closed)return;
  const connection=peer,epoch=connectionEpoch,started=Date.now();
  const status=element('metricStatus'),button=element('exportLiveMetrics');
  metricsBusy=true;button.disabled=true;status.textContent='Midiendo…';
  try{
    const before=summarizeLiveStats(await connection.getStats(),video.getVideoPlaybackQuality?.(),0);
    await new Promise(resolve=>setTimeout(resolve,1500));
    const after=summarizeLiveStats(await connection.getStats(),video.getVideoPlaybackQuality?.(),Date.now()-started);
    if(peer!==connection||epoch!==connectionEpoch||closed)return;
    const delta=(key)=>before[key]!==null&&after[key]!==null&&after[key]>=before[key]?after[key]-before[key]:null;
    const frames=delta('framesDecoded'),drops=delta('droppedVideoFrames'),total=delta('totalVideoFrames'),bytes=delta('bytesReceived');
    const report={schema:1,scope:'local receiver',collectedAt:new Date().toISOString(),forcedRelay:relayDiagnostic,
      before,after,packetLossPercent:livePacketLossPercent(before,after),measuredDecodedFps:frames===null?null:frames*1000/after.intervalMs,
      droppedFramePercent:drops===null||!total?null:drops*100/total,
      receivedBitrateBps:bytes===null?null:bytes*8000/after.intervalMs,
      note:'RTT is round-trip network time, not glass-to-glass latency; no physical certification implied'};
    const url=URL.createObjectURL(new Blob([JSON.stringify(report,null,2)],{type:'application/json'}));
    try{const a=document.createElement('a');a.href=url;a.download='cinema-live-diagnostics.json';a.click();}
    finally{setTimeout(()=>URL.revokeObjectURL(url),1000);}
    status.textContent='Diagnóstico exportado';
  }catch{if(peer===connection&&epoch===connectionEpoch)status.textContent='No hay métricas disponibles.';}
  finally{if(epoch===connectionEpoch){metricsBusy=false;button.disabled=false;}}
}
async function describeRoute(connection){
  try{
    const stats=await connection.getStats();
    if(peer!==connection||connection.connectionState!=='connected')return;
    let pair=null;
    stats.forEach(item=>{
      if(item.type==='transport'&&item.selectedCandidatePairId)
        pair=stats.get(item.selectedCandidatePairId)||pair;
      if(item.type==='candidate-pair'&&item.selected&&item.state==='succeeded')
        pair=item;
    });
    const local=pair&&stats.get(pair.localCandidateId);
    const remote=pair&&stats.get(pair.remoteCandidateId);
    const viaRelay=local?.candidateType==='relay'||remote?.candidateType==='relay';
    message('● DIRECTO CONECTADO · '+(viaRelay?'TURN RELÉ':'WebRTC cifrado'+
      (local?' · '+local.candidateType:' · ruta por confirmar')));
  }catch{
    if(peer===connection&&!closed)message('● DIRECTO CONECTADO · WebRTC cifrado');
  }
}
function openWake(channel){
  if(channel!==wakeChannel||channel.opening||channel.ws||Date.now()<channel.retry)return;
  channel.opening=true;
  const retry=()=>{channel.failures=Math.min(6,channel.failures+1);channel.retry=Date.now()+1000*2**channel.failures;};
  api('guest/socket-ticket',{method:'POST'}).then(data=>{
    if(channel!==wakeChannel)return;
    if(!/^[a-f0-9]{64}$/.test(data.ticket))throw Error('Ticket inválido');
    const url=new URL(base+'/guest/socket',location.href);url.protocol='wss:';
    const ws=new WebSocket(url,['cinema.v1','ticket.'+data.ticket]);
    channel.ws=ws;
    ws.onmessage=e=>{
      if(channel!==wakeChannel||ws!==channel.ws)return;
      try{
        const n=JSON.parse(e.data).revision;
        if(!Number.isSafeInteger(n)||n<0)throw Error();
        channel.pending=n;channel.failures=0;void poll();
      }catch{ws.close();}
    };
    ws.onclose=()=>{if(channel.ws===ws){channel.ws=null;channel.pending=null;retry();}};
  }).catch(retry).finally(()=>{channel.opening=false;});
}
async function maintainRelay(connection,epoch){
  const current=()=>peer===connection&&epoch===connectionEpoch&&!closed;
  if(renewAt&&Date.now()>=renewAt){
    renewAt=Date.now()+30000;
    try{
      const grant=await api('guest/turn');
      if(!current())return;
      connection.setConfiguration({...connection.getConfiguration(),iceServers:grant.iceServers});
      renewAt=Date.now()+Math.max(30,grant.ttl-40)*1000;
    }catch{}
  }
  if(!turnAvailable||Date.now()<usageAt||!current())return;
  usageAt=Date.now()+30000;
  try{
    const stats=await connection.getStats();if(!current())return;
    const activePairs=new Map();
    stats.forEach(p=>{
      if(p.type!=='candidate-pair'||(stats.get(p.localCandidateId)?.candidateType!=='relay'&&stats.get(p.remoteCandidateId)?.candidateType!=='relay'))return;
      const current=(p.bytesReceived||0)+(p.bytesSent||0),previous=relayPairs.get(p.id)||0;
      if(!Number.isSafeInteger(current)||current<0)return;
      activePairs.set(p.id,current);
      observedRelayBytes+=current>=previous?current-previous:current;
    });
    relayPairs=activePairs;
    const bytes=observedRelayBytes;
    if(Number.isSafeInteger(bytes)&&bytes>reportedBytes){
      await api('guest/usage',{method:'POST',body:{bytes}});
      if(current())reportedBytes=bytes;
    }
  }catch{}
}
async function poll(){
  if(!peer||closed||!viewerToken||pollBusy)return;
  if(Date.now()<nextPollAt)return;
  if(wakeChannel)openWake(wakeChannel);
  if(negotiationTimedOut(peer.connectionState,Date.now()-peerCreatedAt,document.hidden===true)){
    message('La negociación no ha terminado. Recuperando el directo…');
    disconnect(true,false,true);queueRecovery(2500);return;
  }
  const epoch=connectionEpoch,connection=peer,token=viewerToken;
  const channel=wakeChannel,notice=channel?.pending;
  const acknowledgedIce=remoteIceAck,acknowledgedAnswer=seenAnswer;
  if(channel?.ws?.readyState===1&&notice==null&&Date.now()-channel.last<20000&&!iceQueue.length)return;
  const current=()=>epoch===connectionEpoch&&peer===connection&&!closed;
  pollBusy=true;
  let sending=null;
  try{
    const params=new URLSearchParams({chatSince:String(remoteChatRevision)});
    if(seenAnswer)params.set('answerSeen','1');
    if(remoteIceAck)params.set('iceAck',String(remoteIceAck));
    const data=await api('guest/poll?'+params,{authToken:token});
    if(!current())return;
    renderRemoteChat(data.chat);
    if(pollFailures>0&&connection.connectionState==='connected'&&!missingVideoTooLong())describeRoute(connection);
    pollFailures=0;nextPollAt=0;
    if(data.error){
      message('Error de negociación del anfitrión: '+String(data.error));
      disconnect(false,false,true);
      queueRecovery(3000);
      return;
    }
    if(data.answer&&!seenAnswer){
      await connection.setRemoteDescription({type:'answer',sdp:data.answer});
      if(!current())return;
      seenAnswer=true;
      for(const entry of pending){
        await connection.addIceCandidate(entry).catch(()=>{});
        if(!current())return;
      }
      pending=[];
    }
    for(const c of data.candidates||[]){
      if(!current())return;
      // Legacy brokers have no sequence. Preserve their existing early ICE
      // handling; the current broker retains numbered entries until acknowledged.
      const sequenced=Number.isSafeInteger(c.seq)&&c.seq>0;
      if(sequenced){
        if(c.seq<=remoteIceAck)continue;
        if(c.seq!==remoteIceAck+1)throw Error('Secuencia ICE incompleta');
        if(!seenAnswer)break; // leave on broker until the SDP is installed
        const entry={candidate:atob(c.data),sdpMid:c.mid||null,sdpMLineIndex:c.line};
        try{await connection.addIceCandidate(entry);}
        catch(error){
          if(!current())return;
          message('Candidato ICE incompatible. Recuperando negociación…');
          disconnect(true,false,true);queueRecovery(2500);return;
        }
        if(!current())return;
        remoteIceAck=c.seq;
      }else{
        const entry={candidate:atob(c.data),sdpMid:c.mid||null,sdpMLineIndex:c.line};
        if(seenAnswer)await connection.addIceCandidate(entry).catch(()=>{});
        else if(pending.length<128)pending.push(entry);
      }
    }
    if(current())sending=flushIce(epoch);
    if(channel&&current()){
      channel.last=acknowledgedIce===remoteIceAck&&acknowledgedAnswer===seenAnswer?Date.now():0;
      if(notice!=null&&channel.pending===notice&&channel.ws?.readyState===1){
        channel.ws.send(JSON.stringify({ack:notice}));channel.pending=null;
      }
    }
    if(canRestart&&current())await maintainRelay(connection,epoch);
    // ICE can say connected while no remote video track or decoder ever
    // arrives. Retry after a long grace; static but visible frames stay intact.
    if(current()&&connection.connectionState==='connected'&&
        document.hidden!==true&&missingVideoTooLong()){
      message('WebRTC conectado sin imagen. Recuperando el receptor…');
      disconnect(true,false,true);
      queueRecovery(2500);
    }
  }catch(e){
    if(!current())return;
    pollFailures=Math.min(8,pollFailures+1);
    const delay=signalingBackoff(pollFailures,e.status);
    nextPollAt=Date.now()+delay;
    if(e.status===429)retryNotBefore=Math.max(retryNotBefore,nextPollAt);
    message(connection.connectionState==='connected'&&video.srcObject?'Imagen conectada · recuperando señalización…':'Señalización interrumpida: '+e.message);
    if(e.status===403){
      // Server discarded the peer while Android throttled this background tab.
      disconnect(false,false,true);
      queueRecovery(2000);
    }else if(e.status===404||e.status===410){
      clearTabPin();
      disconnect(false,false,false);
      message('La sala ya no existe. Solicita un enlace nuevo.');
    }
  }finally{
    if(epoch===connectionEpoch)pollBusy=false;
    if(sending)await sending;
  }
}
function setJoinBusy(busy){
  const button=element('join'),input=element('pin');
  button.disabled=busy;input.disabled=busy;
  button.setAttribute('aria-busy',String(busy));
  button.textContent=busy?'Entrando…':'Entrar y conectar';
}
function joinMessage(status,accepted){
  if(status===403&&!accepted)return 'Comprueba el PIN que te ha facilitado el anfitrión.';
  if(status===404||status===410)return 'Esta sala ya no está disponible. Pide una nueva invitación.';
  if(status===409)return 'La sala está completa. Pide al anfitrión que libere una plaza.';
  if(status===429)return 'Demasiados intentos. Espera un minuto antes de volver a conectar.';
  return 'No se pudo conectar con el directo. Comprueba tu conexión e inténtalo de nuevo.';
}
async function connect(auto=false){
  if(connecting||(peer&&!closed))return;
  if(typeof RTCPeerConnection!=='function'){
    suppressAutoResume=true;
    element('gate').hidden=false;stage.hidden=true;element('actions').hidden=true;
    message('Este navegador no admite WebRTC. Abre la invitación en un navegador compatible.');
    return;
  }
  if(!auto)suppressAutoResume=false;
  if(auto&&suppressAutoResume)return;
  if(Date.now()<retryNotBefore){
    message('Espera unos segundos antes de volver a conectar.');
    if(tabPin()&&!suppressAutoResume)queueRecovery(retryNotBefore-Date.now());
    return;
  }
  const epoch=++connectionEpoch;
  connecting=true;
  let credentialsAccepted=false;
  const pin=element('pin').value.trim();
  if(!/^\d{6}$/.test(pin)){
    message('PIN incorrecto: deben ser seis cifras');element('pin').setAttribute('aria-invalid','true');element('pin').focus?.();connecting=false;return;
  }
  setJoinBusy(true);element('pin').setAttribute('aria-invalid','false');
  closed=false;
  // A fresh tab resumes silently; a reconnect within this tab preserves a prior choice.
  if(!auto){soundRequested=true;soundAuthorizedInTab=true;}
  video.muted=!soundRequested;
  // Start audio from the actual gesture, but never block signaling on autoplay policy.
  const AudioContextClass=window.AudioContext||window.webkitAudioContext;
  if(!auto&&AudioContextClass&&!audioCtx){try{audioCtx=new AudioContextClass({sampleRate:48000});Promise.resolve(audioCtx.resume()).catch(()=>{});}catch{}}
  try{
    message('Conectando con el directo…');
    const registration=await api('join',{method:'POST',
      body:{pin,resumeToken:storedPeerToken()},authToken:''});
    if(epoch!==connectionEpoch){
      await revokeSessionToken(registration.token);return;
    }
    credentialsAccepted=true;
    retryNotBefore=0;
    viewerToken=registration.token;
    peerId=registration.peerId;
    keepTabPin(pin);
    rememberPeerToken(registration.token);
    // AudioContext is enabled by the deliberate click, and closed at disconnect.
    if(!audioCtx&&AudioContextClass&&(!auto||soundAuthorizedInTab&&soundRequested)){
      try{
        audioCtx=new AudioContextClass({sampleRate:48000});
        Promise.resolve(audioCtx.resume()).catch(()=>{});
      }
      catch{
        if(epoch===connectionEpoch&&audioCtx){
          audioCtx.close().catch(()=>{});audioCtx=null;
        }
      }
      if(epoch!==connectionEpoch)return;
    }
    turnAvailable=registration.turnConfigured===true;
    const relayUnavailable=relayDiagnostic&&!turnAvailable;
    if(relayUnavailable)relayDiagnostic=false;
    if(element('forceRelay')){element('forceRelay').disabled=!turnAvailable;element('forceRelay').setAttribute('aria-pressed',String(relayDiagnostic));element('forceRelay').textContent=relayDiagnostic?'Volver a conexión automática':'Probar conexión por TURN';}
    const connection=new RTCPeerConnection(rtcConfig(registration,relayDiagnostic));
    canRestart=registration.iceRestart===true;
    renewAt=canRestart&&turnAvailable&&registration.ttl?Date.now()+Math.max(30,registration.ttl-40)*1000:0;
    peer=connection;
    peerCreatedAt=Date.now();
    connection.addTransceiver('video',{direction:'recvonly'});
    connection.addTransceiver('audio',{direction:'recvonly'});
    const audio=connection.createDataChannel('cz-internal-pcm',{ordered:false,maxRetransmits:0});
    receiverAudio=audio;
    audio.binaryType='arraybuffer';
    audio.onmessage=e=>{if(peer===connection)decodePcm(e.data)};
    connection.ontrack=e=>{
      if(peer!==connection)return;
      // Audio and video may arrive as different MediaStreams (Safari/Android).
      // Keep one receiver-owned stream instead of replacing its video with audio.
      if(!video.srcObject)video.srcObject=new MediaStream();
      const receiver=video.srcObject;
      if(!receiver.getTracks().some(track=>track.id===e.track.id)){
        for(const track of receiver.getTracks()){
          if(track.kind===e.track.kind&&track.readyState==='ended')receiver.removeTrack(track);
        }
        receiver.addTrack(e.track);
      }
      video.play().catch(()=>{
        if(peer!==connection||closed)return;
        // Browser autoplay rules can change on reconnect. Keep image available.
        video.muted=true;
        video.play().catch(()=>{});
        message('Pulsa Activar imagen y sonido.');
      });
      updateVideoLayout();
    };
    connection.onicecandidate=e=>{
      if(!e.candidate||peer!==connection)return;
      if(!remoteReady){if(pendingLocal.length<128)pendingLocal.push(e.candidate);}
      else sendIce(e.candidate,epoch);
    };
    connection.onconnectionstatechange=()=>{
      if(peer!==connection)return;
      if(connection.connectionState==='connected'){
        if(recoveryTimer!==null){clearTimeout(recoveryTimer);recoveryTimer=null;}
        describeRoute(connection);
      }
      if(connection.connectionState==='failed'||connection.connectionState==='disconnected'){
        message(connection.connectionState==='failed'?
          'La conexión WebRTC falló. Intentando recuperarla…':
          'La red se ha interrumpido. Esperando reconexión…');
        if(recoveryTimer===null)queueRecovery(4200);
      }
    };
    const pendingLocal=[];
    const offer=await connection.createOffer();
    if(epoch!==connectionEpoch)return;
    await connection.setLocalDescription(offer);
    if(epoch!==connectionEpoch)return;
    // Signal the description actually installed by the browser, not the
    // earlier createOffer snapshot (the engine may normalize it).
    const localSdp=connection.localDescription?.sdp;
    if(typeof localSdp!=='string'||!localSdp)throw Error('No se pudo preparar la oferta WebRTC');
    await api('guest/offer',{method:'POST',body:{sdp:localSdp}});
    if(epoch!==connectionEpoch)return;
    remoteReady=true;
    for(const candidate of pendingLocal.splice(0))sendIce(candidate,epoch);
    if(canRestart)restartIceInPlace=async function restart(){
      if(peer!==connection||pollBusy||iceSending||!seenAnswer||connection.signalingState!=='stable')return false;
      restartIceInPlace=null;remoteReady=false;iceQueue=[];pollBusy=true;
      try{
        const offer=await connection.createOffer({iceRestart:true});
        if(epoch!==connectionEpoch)return true;
        await connection.setLocalDescription(offer);
        if(epoch!==connectionEpoch)return true;
        const data=await api('guest/restart',{method:'POST',body:{peerId,sdp:connection.localDescription.sdp}});
        if(epoch!==connectionEpoch)return true;
        if(!data.ok||!/^r[0-9a-f]{24}$/.test(data.peerId))return false;
        peerId=data.peerId;seenAnswer=false;remoteIceAck=0;pending=[];remoteReady=true;peerCreatedAt=Date.now();
        if(wakeChannel)wakeChannel.last=0;
        for(const candidate of pendingLocal.splice(0))sendIce(candidate,epoch);
        restartIceInPlace=restart;
        return true;
      }catch{return false;}finally{if(epoch===connectionEpoch)pollBusy=false;}
    };
    if(registration.realtime&&typeof WebSocket==='function')wakeChannel={ws:null,opening:false,pending:null,last:0,failures:0,retry:0};
    element('gate').hidden=true;
    stage.hidden=false;
    element('actions').hidden=false;
    element('quality').textContent=relayUnavailable?'TURN ya no está disponible. Conexión automática; la prueba de relay no es válida.':registration.turnConfigured?
      'TURN configurado: se usará si la conexión directa falla.':
      'Solo STUN: algunos tipos de NAT impedirán la conexión; pide TURN al anfitrión.';
    timer=setInterval(poll,750);
    await poll();
  }catch(e){
    if(epoch===connectionEpoch){
      const invalidPin=!credentialsAccepted&&e.status===403;
      const roomGone=e.status===404||e.status===410;
      // Wi-Fi/TURN 429/503 errors are NOT a revoked PIN. Preserve session
      // access and retry with backoff rather than dropping to a login screen.
      if(invalidPin||roomGone)clearTabPin();
      const retry=(auto||credentialsAccepted)&&!invalidPin&&!roomGone&&!!tabPin();
      disconnect(true,false,retry);
      if(invalidPin)element('pin').setAttribute('aria-invalid','true');
      message(retry?'No hay señal temporalmente. Recuperando conexión…':joinMessage(e.status,credentialsAccepted));
      if(e.status===429)retryNotBefore=Math.max(retryNotBefore,Date.now()+60000);
      if(retry)queueRecovery(e.status===429?60000:4200);
    }
  }finally{if(epoch===connectionEpoch){connecting=false;setJoinBusy(false);}}
}
function disconnect(send=true,forget=false,preserveScreen=false){
  connectionEpoch++;
  const previous=wakeChannel;wakeChannel=null;previous?.ws?.close();
  restartIceInPlace=null;canRestart=false;renewAt=0;usageAt=0;reportedBytes=0;
  observedRelayBytes=0;relayPairs.clear();
  // Abort obsolete HTTP work, but not the independent keepalive leave request.
  for(const controller of signalingRequests)controller.abort();
  signalingRequests.clear();
  metricsBusy=false;
  if(element('exportLiveMetrics'))element('exportLiveMetrics').disabled=false;
  if(forget){relayDiagnostic=false;turnAvailable=false;}
  if(element('forceRelay')){element('forceRelay').disabled=!relayDiagnostic;element('forceRelay').setAttribute('aria-pressed',String(relayDiagnostic));element('forceRelay').textContent=relayDiagnostic?'Volver a conexión automática':'Probar conexión por TURN';}
  remoteChatBusy=false;
  if(element('remoteChatSend'))element('remoteChatSend').disabled=false;
  if(element('remoteChatStatus'))element('remoteChatStatus').textContent='';
  if(forget||!preserveScreen){
    remoteChatOpen(false);remoteChatRevision=0;remoteChatFingerprint='';
    element('remoteChatFeed')?.replaceChildren();
    if(element('remoteChatText'))element('remoteChatText').value='';
    element('remoteFullChat')?.setAttribute('data-unread','false');
  }
  closed=true;
  connecting=false;
  if(forget){suppressAutoResume=true;clearTabPin();soundRequested=false;soundAuthorizedInTab=false;}
  if(recoveryTimer!==null){clearTimeout(recoveryTimer);recoveryTimer=null;}
  if(timer!==null){clearInterval(timer);timer=null;}
  if(receiverAudio){receiverAudio.onmessage=null;try{receiverAudio.close()}catch{}receiverAudio=null;}
  if(peer){const old=peer;peer=null;old.ontrack=null;old.onicecandidate=null;old.onconnectionstatechange=null;try{old.close()}catch{}}
  if(audioCtx){try{audioCtx.close()}catch{}audioCtx=null;audioAt=0;}
  video.pause();video.srcObject=null;
  updateVideoLayout();
  const oldToken=viewerToken;
  viewerToken='';peerId='';remoteReady=false;pending=[];seenAnswer=false;remoteIceAck=0;
  // Never delay the user's UI by waiting for an unreachable network. An
  // authenticated resumeToken lets the server reclaim the old slot on retry.
  const leaving=send?revokeSessionToken(oldToken):Promise.resolve();
  iceQueue=[];iceSending=false;iceFailures=0;nextIceAt=0;pollBusy=false;pollFailures=0;nextPollAt=0;
  setJoinBusy(false);
  if(!preserveScreen){
    // Leave fullscreen/theater/PiP before showing the PIN form.
    if(document.fullscreenElement===stage&&document.exitFullscreen){try{Promise.resolve(document.exitFullscreen()).catch(()=>{});}catch{}}
    if(document.pictureInPictureElement===video&&document.exitPictureInPicture){try{Promise.resolve(document.exitPictureInPicture()).catch(()=>{});}catch{}}
    if(video.webkitDisplayingFullscreen&&typeof video.webkitExitFullscreen==='function'){try{video.webkitExitFullscreen();}catch{}}
    clearTheater();
    element('gate').hidden=false;stage.hidden=true;element('actions').hidden=true;
  }
  return leaving;
}
const fragment=new URLSearchParams(location.hash.slice(1));
const restoredPin=tabPin(),incomingPin=fragment.get('pin')||'';
if(/^\d{6}$/.test(incomingPin))element('pin').value=incomingPin;
else if(restoredPin)element('pin').value=restoredPin;
history.replaceState(null,'',location.pathname);
element('join').addEventListener('click',()=>connect(false));
element('pin').addEventListener('keydown',event=>{if(event.key==='Enter'&&!event.isComposing){event.preventDefault();connect(false)}});
element('pin').addEventListener('input',()=>element('pin').setAttribute('aria-invalid','false'));
if(restoredPin&&element('pin').value===restoredPin){
  // Display the receiver immediately instead of flashing the PIN / logo UI
  // on refresh; a failed authentication will return to the form.
  element('gate').hidden=true;stage.hidden=false;element('actions').hidden=false;
  message('Recuperando esta pestaña…');
  connect(true);
}
element('fullscreen').addEventListener('click',async()=>{
  if(document.fullscreenElement===stage||stage.classList.contains('theater'))
    await exitFullscreen();
  else await enterFullscreen();
});
element('exitScreen').addEventListener('click',exitFullscreen);
element('remoteFullChat')?.addEventListener('click',()=>remoteChatOpen(element('remoteChat').hidden));
element('remoteChatClose')?.addEventListener('click',()=>{remoteChatOpen(false);element('remoteFullChat')?.focus?.();});
document.addEventListener('keydown',event=>{
  if(event.key==='Escape'&&!event.isComposing&&element('remoteChat')&&!element('remoteChat').hidden){
    event.preventDefault();remoteChatOpen(false);element('remoteFullChat')?.focus?.();
  }
});
element('remoteChatForm')?.addEventListener('submit',sendRemoteChat);
element('remotePicture')?.addEventListener('dblclick',e=>{if(!e.target?.closest?.('button,input,video')&&!element('remoteChat').hidden)remoteChatOpen(false);});
element('landscape').addEventListener('click',requestLandscape);
element('rotate').addEventListener('click',()=>{
  rotation=(rotation+90)%360;
  element('rotate').textContent='↻ Girar '+((rotation+90)%360)+'°';
  element('rotate').setAttribute('aria-pressed',rotation?'true':'false');
  updateVideoLayout();
});
element('fit').addEventListener('click',()=>{
  const cover=!stage.classList.contains('cover');
  stage.classList.toggle('cover',cover);
  element('fit').setAttribute('aria-pressed',cover?'true':'false');
  element('fit').textContent=cover?'▣ Encajar':'▣ Rellenar';
});
element('pip').addEventListener('click',togglePip);
video.addEventListener('resize',updateVideoLayout);
if(typeof window.addEventListener==='function')
  window.addEventListener('resize',updateVideoLayout);
if(typeof document.addEventListener==='function')
  document.addEventListener('fullscreenchange',()=>{
    if(document.fullscreenElement!==stage)clearTheater();
    updateVideoLayout();
  });
updateVideoLayout();
element('disconnect').addEventListener('click',()=>{
  disconnect(true,true);message('Has salido del directo.');
});
element('exportLiveMetrics')?.addEventListener('click',exportLiveMetrics);
element('forceRelay')?.addEventListener('click',()=>{
  if((!turnAvailable&&!relayDiagnostic)||connecting||Date.now()<retryNotBefore)return;
  relayDiagnostic=!relayDiagnostic;
  element('forceRelay').setAttribute('aria-pressed',String(relayDiagnostic));
  element('forceRelay').textContent=relayDiagnostic?'Volver a conexión automática':'Probar conexión por TURN';
  element('reconnect').click();
});
element('reconnect').addEventListener('click',async()=>{
  if(Date.now()<retryNotBefore){message('Espera unos segundos antes de volver a conectar.');return;}
  if(connecting||suppressAutoResume)return;
  disconnect(true,false,true);
  // Reconnecting is not a request to unmute the stream.
  await connect(true);
});
element('activate').addEventListener('click',async()=>{
  if(closed||!peer)return;
  const epoch=connectionEpoch,connection=peer;
  soundRequested=true;soundAuthorizedInTab=true;
  const AudioContextClass=window.AudioContext||window.webkitAudioContext;
  if(!audioCtx&&AudioContextClass){
    try{audioCtx=new AudioContextClass({sampleRate:48000});}catch{}
  }
  if(audioCtx&&audioCtx.state!=='running')try{Promise.resolve(audioCtx.resume()).catch(()=>{});}catch{}
  if(epoch!==connectionEpoch||peer!==connection||closed)return;
  video.muted=false;
  await video.play().catch(()=>{
    if(epoch===connectionEpoch&&peer===connection&&!closed)message('Tu navegador no ha autorizado la reproducción.');
  });
});
document.addEventListener('visibilitychange',()=>{if(!document.hidden)maybeRecover();});
addEventListener('focus',()=>maybeRecover());
addEventListener('online',()=>maybeRecover());
addEventListener('pageshow',event=>{if(event&&event.persisted)maybeRecover();});
addEventListener('pagehide',()=>{soundRequested=false;soundAuthorizedInTab=false;disconnect(true,false,true);});
video.addEventListener('volumechange',()=>{
  // Programmatic autoplay fallback is not a new authorization. Muting is respected.
  if(!closed&&peer&&video.muted)soundRequested=false;
});
