'use strict';
const room = location.pathname.split('/').pop();
const base = '/api/rooms/' + room;
const element = id => document.getElementById(id);
const info = element('status'),video=element('video');
let viewerToken='',peer=null,peerId='',timer=null,audioCtx=null,audioAt=0;
let remoteReady=false,pending=[],seenAnswer=false,closed=false;
let iceQueue=[],iceSending=false,pollBusy=false;

function message(s){info.textContent=s;}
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
  const leaving=send&&viewerToken?
    api('guest/leave',{method:'POST',body:{},keepalive:true}).catch(()=>{}):
    Promise.resolve();
  viewerToken='';peerId='';remoteReady=false;pending=[];seenAnswer=false;
  iceQueue=[];iceSending=false;pollBusy=false;
  element('join').disabled=false;element('gate').hidden=false;element('actions').hidden=true;
  return leaving;
}
const fragment=new URLSearchParams(location.hash.slice(1));
if(/^\d{6}$/.test(fragment.get('pin')||''))element('pin').value=fragment.get('pin');
history.replaceState(null,'',location.pathname);
element('join').addEventListener('click',connect);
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
