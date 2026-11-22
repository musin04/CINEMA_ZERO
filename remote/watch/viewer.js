'use strict';
const room = location.pathname.split('/').pop();
const base = '/api/rooms/' + room;
const element = id => document.getElementById(id);
const info = element('status'),video=element('video'),stage=element('stage');
let rotation=0;
let viewerToken='',peer=null,peerId='',timer=null,audioCtx=null,audioAt=0;
let remoteReady=false,pending=[],seenAnswer=false,closed=false;
let iceQueue=[],iceSending=false,pollBusy=false;

function message(s){info.textContent=s;}
/** Display rotation is local to this viewer: it never rotates the host's device. */
function updateVideoLayout(){
  const width=Number(video.videoWidth)||16,height=Number(video.videoHeight)||9;
  const swapped=rotation===90||rotation===270;
  const portrait=swapped?height<width:width<height;
  stage.classList.toggle('manual-rotate',rotation!==0);
  if(stage.style){
    stage.style.aspectRatio=swapped?height+'/'+width:width+'/'+height;
    const box=typeof stage.getBoundingClientRect==='function'?
      stage.getBoundingClientRect():{width:0,height:0};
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
function clearTheater(){
  stage.classList.remove('theater');
  if(document.body&&document.body.classList)document.body.classList.remove('remote-theater');
}
async function enterFullscreen(){
  clearTheater();
  if(stage.requestFullscreen){
    try{await stage.requestFullscreen();updateVideoLayout();return true;}catch{}
  }
  // Safari may only provide fullscreen on the native HTMLVideoElement.
  if(typeof video.webkitEnterFullscreen==='function'){
    try{video.webkitEnterFullscreen();return true;}catch{}
  }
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
  if (!audioCtx || audioCtx.state!=='running' || !(bytes instanceof ArrayBuffer) ||
      !bytes.byteLength || bytes.byteLength>4096 || (bytes.byteLength&1))return;
  const view=new DataView(bytes),count=bytes.byteLength/2,buf=audioCtx.createBuffer(1,count,48000);
  const out=buf.getChannelData(0);
  for(let i=0;i<count;i++)out[i]=view.getInt16(2*i,true)/32768;
  const now=audioCtx.currentTime;
  if(audioAt<now+0.02||audioAt>now+0.3)audioAt=now+0.08;
  const source=audioCtx.createBufferSource();
  source.buffer=buf;source.connect(audioCtx.destination);
  try{source.start(audioAt);audioAt+=buf.duration;}catch{}
}
async function api(path,options={}) {
  const response=await fetch(base+'/'+path,{
    method:options.method||'GET',
    headers:{...(options.body?{'Content-Type':'application/json'}:{}),
      ...(viewerToken?{'Authorization':'Bearer '+viewerToken}:{})},
    body:options.body?JSON.stringify(options.body):undefined,
    cache:'no-store',credentials:'omit',keepalive:!!options.keepalive,
    signal:typeof AbortSignal!=='undefined'&&AbortSignal.timeout?AbortSignal.timeout(8500):undefined
  });
  const data=await response.json().catch(()=>({}));
  if(!response.ok)throw Error(data.error||'Error HTTP '+response.status);
  return data;
}
async function sendIce(candidate){
  if(closed||!candidate||!candidate.candidate)return;
  if(iceQueue.length>=128){
    message('ICE saturado: sal y vuelve a entrar para renegociar.');return;
  }
  iceQueue.push({
    candidate:candidate.candidate,mid:candidate.sdpMid||'',
    line:candidate.sdpMLineIndex
  });
  await flushIce();
}
async function flushIce(){
  if(iceSending||!remoteReady||closed||!viewerToken)return;
  iceSending=true;
  try{
    while(iceQueue.length&&!closed&&remoteReady){
      try{await api('guest/candidate',{method:'POST',body:iceQueue[0]});}
      catch(e){message('Reintentando candidatos ICE: '+e.message);break;}
      iceQueue.shift();
    }
  }finally{iceSending=false;}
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
    const viaRelay=!!local&&local.candidateType==='relay';
    message('● DIRECTO CONECTADO · '+(viaRelay?'TURN RELÉ':'WebRTC cifrado'+
      (local?' · '+local.candidateType:' · ruta por confirmar')));
  }catch{message('● DIRECTO CONECTADO · WebRTC cifrado');}
}
async function poll(){
  if(!peer || closed || !viewerToken || pollBusy)return;
  pollBusy=true;
  try{
    const data=await api('guest/poll');
    if(data.error){message('El anfitrión rechazó el directo: '+String(data.error));disconnect(false);return;}
    if(data.answer&&!seenAnswer){
      await peer.setRemoteDescription({type:'answer',sdp:data.answer});
      seenAnswer=true;
      for(const entry of pending)await peer.addIceCandidate(entry).catch(()=>{});
      pending=[];
    }
    for(const c of data.candidates||[]){
      const entry={candidate:atob(c.data),sdpMid:c.mid||null,sdpMLineIndex:c.line};
      if(seenAnswer)await peer.addIceCandidate(entry).catch(()=>{});
      else if(pending.length<128)pending.push(entry);
    }
    await flushIce();
  }catch(e){
    message('Señalización interrumpida; reintentando: '+e.message);
  }finally{pollBusy=false;}
}
async function connect(){
  const pin=element('pin').value.trim();
  if(!/^\d{6}$/.test(pin)){message('PIN incorrecto: deben ser seis cifras');return;}
  element('join').disabled=true;
  closed=false;
  try{
    message('Validando PIN y negociando WebRTC…');
    const registration=await api('join',{method:'POST',body:{pin}});
    viewerToken=registration.token;
    peerId=registration.peerId;
    // AudioContext is enabled by the deliberate click, and closed at disconnect.
    const AudioContextClass=window.AudioContext||window.webkitAudioContext;
    if(AudioContextClass){
      try{audioCtx=new AudioContextClass({sampleRate:48000});await audioCtx.resume();}
      catch{audioCtx=null;}
    }
    const connection=new RTCPeerConnection({iceServers:registration.iceServers||[]});
    peer=connection;
    connection.addTransceiver('video',{direction:'recvonly'});
    connection.addTransceiver('audio',{direction:'recvonly'});
    const audio=connection.createDataChannel('cz-internal-pcm',{ordered:false,maxRetransmits:0});
    audio.binaryType='arraybuffer';
    audio.onmessage=e=>{if(peer===connection)decodePcm(e.data)};
    connection.ontrack=e=>{
      if(peer!==connection)return;
      if(e.streams&&e.streams[0])video.srcObject=e.streams[0];
      else{
        if(!video.srcObject)video.srcObject=new MediaStream();
        video.srcObject.addTrack(e.track);
      }
      video.play().catch(()=>message('Pulsa Activar imagen y sonido.'));
      updateVideoLayout();
    };
    connection.onicecandidate=e=>{
      if(!e.candidate||peer!==connection)return;
      if(!remoteReady){if(pendingLocal.length<128)pendingLocal.push(e.candidate);}
      else sendIce(e.candidate);
    };
    connection.onconnectionstatechange=()=>{
      if(peer!==connection)return;
      if(connection.connectionState==='connected')describeRoute(connection);
      if(connection.connectionState==='failed')
        message('No se encontró ruta WebRTC: verifica TURN/TLS 443 y vuelve a entrar.');
      else if(connection.connectionState==='disconnected')
        message('Se perdió la red; WebRTC intenta recuperarse…');
    };
    const pendingLocal=[];
    const offer=await connection.createOffer();
    await connection.setLocalDescription(offer);
    await api('guest/offer',{method:'POST',body:{sdp:offer.sdp}});
    remoteReady=true;
    for(const candidate of pendingLocal)sendIce(candidate);
    element('gate').hidden=true;
    stage.hidden=false;
    element('actions').hidden=false;
    element('quality').textContent=registration.turnConfigured?
      'TURN configurado: se usará si la conexión directa falla.':
      'Solo STUN: algunos tipos de NAT impedirán la conexión; pide TURN al anfitrión.';
    timer=setInterval(poll,750);
    await poll();
  }catch(e){
    message('No se pudo conectar: '+e.message);
    disconnect(true); // Revoke the allocated guest slot when offer fails.
    element('join').disabled=false;
  }
}
function disconnect(send=true){
  closed=true;
  if(timer!==null){clearInterval(timer);timer=null;}
  if(peer){try{peer.close()}catch{}peer=null;}
  if(audioCtx){try{audioCtx.close()}catch{}audioCtx=null;audioAt=0;}
  video.pause();video.srcObject=null;
  updateVideoLayout();
  const leaving=send&&viewerToken?
    api('guest/leave',{method:'POST',body:{},keepalive:true}).catch(()=>{}):
    Promise.resolve();
  viewerToken='';peerId='';remoteReady=false;pending=[];seenAnswer=false;
  iceQueue=[];iceSending=false;pollBusy=false;
  element('join').disabled=false;element('gate').hidden=false;stage.hidden=true;element('actions').hidden=true;
  return leaving;
}
const fragment=new URLSearchParams(location.hash.slice(1));
if(/^\d{6}$/.test(fragment.get('pin')||''))element('pin').value=fragment.get('pin');
history.replaceState(null,'',location.pathname);
element('join').addEventListener('click',connect);
element('fullscreen').addEventListener('click',async()=>{
  if(document.fullscreenElement===stage||stage.classList.contains('theater'))
    await exitFullscreen();
  else await enterFullscreen();
});
element('exitScreen').addEventListener('click',exitFullscreen);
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
element('disconnect').addEventListener('click',()=>{disconnect();message('Has salido del directo.')});
element('reconnect').addEventListener('click',async()=>{
  await disconnect(true);
  if(!closed)return;
  await connect();
});
element('activate').addEventListener('click',async()=>{
  if(audioCtx&&audioCtx.state!=='running')await audioCtx.resume().catch(()=>{});
  await video.play().catch(()=>message('Tu navegador no ha autorizado la reproducción.'));
});
addEventListener('pagehide',()=>disconnect());
