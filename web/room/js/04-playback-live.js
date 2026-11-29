let liveFrameCallbackId=null,liveAudioChannel=null;
// Internal audio is optional PCM16 mono 48k over the authenticated RTC
// DataChannel. It is not an RTP audio track, and cannot bypass Android's
// capture restrictions or guarantee A/V sync on all browsers.
function playLiveInternalPcm(raw){
 const ctx=liveAudioCtx;
 if(liveVideo.paused||liveVideo.muted||liveVideo.volume===0||!ctx||ctx.state!=='running'||!(raw instanceof ArrayBuffer))return;
 const length=raw.byteLength>>>1;
 if(!length||length>4096||raw.byteLength%2)return;
 const now=ctx.currentTime;
 const next=liveAudioNextAt<now+0.025?now+0.08:liveAudioNextAt;
 if(next+length/48000>now+0.25)return;
 const decoded=ctx.createBuffer(1,length,48000);
 const samples=decoded.getChannelData(0),pcm=new DataView(raw);
 const volume=Number.isFinite(liveVideo.volume)?Math.max(0,Math.min(1,liveVideo.volume)):1;
 for(let i=0;i<length;i++)samples[i]=pcm.getInt16(i*2,true)/32768*volume;
 const output=ctx.createBufferSource();
 output.buffer=decoded;output.connect(ctx.destination);
 output.onended=()=>{try{output.disconnect?.()}catch{}};
 try{output.start(next)}catch(e){try{output.disconnect?.()}catch{}return}
 liveAudioNextAt=next+decoded.duration;
}
// Keep the deadline through the response body, including on older WebViews.
async function roomJson(path,options={},readBody=true){
 const controller=typeof AbortController==='function'?new AbortController():null;
 const timer=controller?setTimeout(()=>controller.abort(),8500):null;
 if(controller&&!options.keepalive)pageRequests.add(controller);
 try{
  const result=await fetch(path,{...options,signal:controller?.signal});
  const data=result.ok&&readBody?await result.json():null;
  return {ok:result.ok,status:result.status,data};
 }finally{
  if(timer!==null)clearTimeout(timer);
  pageRequests.delete(controller);
 }
}
async function livePost(data,keepalive=false){
 const response=await roomJson('/api/live/'+token,{method:'POST',
  headers:{'Content-Type':'application/x-www-form-urlencoded','X-Cinema-Control':'1'},
  body:new URLSearchParams(data),credentials:'same-origin',cache:'no-store',
  keepalive:keepalive===true});
 if(!response.ok)throw Error('Señalización HTTP '+response.status);
 return response.data;
}
async function refreshLiveStatus(){
 if(!roomAuthorized||!pageActive||liveStatusBusy)return;
 const epoch=pageEpoch;
 liveStatusBusy=true;
 try{
  const response=await roomJson('/api/live/'+token,{cache:'no-store'});
  if(epoch!==pageEpoch||!pageActive)return;
  if(!response.ok||typeof response.data?.active!=='boolean')
   throw Error('Estado LIVE no disponible');
  const info=response.data;liveInfo=info;
  const nextSession=typeof info.session==='string'?info.session:'';
  const sessionReplaced=!!nextSession&&!!liveSessionId&&
   nextSession!==liveSessionId;
  if(sessionReplaced){
   if(livePc)leaveLive(false);
   liveAutoAttempts=0;liveAutoRetryAt=0;liveAutoOpened=false;
   liveState('El anfitrión ha reiniciado LIVE. Conectando a la nueva emisión…');
  }
  if(nextSession)liveSessionId=nextSession;
  const wasLive=liveWasActive;
  liveWasActive=!!info.active;
  el('liveSection').hidden=!info.active;
  el('liveStandby').hidden=!!info.active;
  if(!info.active){
   setTextIfChanged(el('liveStandbyStatus'),'El anfitrión no está compartiendo pantalla.');
   liveSessionId='';
   liveAutoAttempts=0;liveAutoOpened=false;liveAutoRetryAt=0;liveOptedOut=false;
   remember('cz_live_optout_'+token,'0');
   if(livePc)leaveLive(false);
   return;
  }
  if(!wasLive&&!isHost&&!liveOptedOut&&!liveAutoOpened&&
     (currentScreen==='player'||currentScreen==='party')){
   liveAutoOpened=true;
   cinemaScreen('live'); // The host is sharing: show the actual LIVE surface first.
  }
  // Monitor every decoded frame: ICE and one initial picture cannot prove
  // the stream still advances after rotation or resuming the app.
  if(livePc&&liveJoinStartedAt&&!liveJoining&&document.hidden!==true&&
     ((!liveReceivedFirstFrame&&Date.now()-liveJoinStartedAt>10000)||
      (liveReceivedFirstFrame&&liveLastFrameAt>0&&
       Date.now()-liveLastFrameAt>liveLastFrameTimeout&&
       (livePc.connectionState==='failed'||livePc.connectionState==='disconnected'||
        (liveVideo.readyState!==undefined&&liveVideo.readyState<2))))){
   if(!liveOptedOut){
    leaveLive(true);
    scheduleLiveRetry('No llegan fotogramas nuevos. Reconectando vídeo sin cerrar la sala…',1600);
   }else if(!liveMissingFrameWarned){
    liveMissingFrameWarned=true;
    liveState('No llegan imágenes nuevas. Pulsa Reconectar; si persiste, el anfitrión puede detener solo LIVE y volver a compartir sin cerrar la sala.');
   }
  }
  // Receive-only, muted autoplay can paint the first frames without a tap.
  // Unmuting is always a deliberate action by this receiver.
  if(!liveOptedOut&&currentScreen==='live'&&!livePc&&!liveJoining&&
     document.hidden!==true&&Date.now()>=liveAutoRetryAt){
   // Receiver only: retain the running host MediaProjection.
   liveAutoAttempts=Math.min(8,liveAutoAttempts+1);
   joinLive(true);
  }
  el('liveInfo').textContent=(info.width||'—')+' × '+(info.height||'—')+
   ' · '+(info.fps||'—')+' FPS objetivo · '+(info.bitrate?Math.round(info.bitrate/1000):'—')+
   ' kbps máximo · Audio: '+(info.audio==='microphone'?'micrófono':
    info.audio==='internal'?'interno permitido · experimental':
    info.audioError?'no disponible ('+String(info.audioError).slice(0,80)+')':'no incluido')+
   ' · '+(info.viewers||0)+'/'+(info.maxViewers||4)+' receptores';
 }catch(e){
  if(epoch===pageEpoch&&pageActive&&!liveWasActive)
   setTextIfChanged(el('liveStandbyStatus'),'No se pudo comprobar el directo. Reintentando…');
 }
 finally{if(epoch===pageEpoch)liveStatusBusy=false;}
}
async function sendLiveCandidate(candidate,id=livePeerId){
 if(!id||id!==livePeerId)return; // Ignore ICE from a closed/replaced PeerConnection.
 try{
  await livePost({action:'ice',id,mid:candidate.sdpMid||'',
   line:String(candidate.sdpMLineIndex),data:btoa(candidate.candidate)});
 }catch(e){liveState('ICE local no enviado; comprueba la conexión Wi-Fi')}
}
async function pollLive(){
 if(!livePc||livePolling)return;
 const peer=livePc,id=livePeerId,attempt=liveGeneration;
 const current=()=>liveGeneration===attempt&&livePc===peer&&livePeerId===id;
 livePolling=true;
 try{
  const response=await roomJson('/api/live/'+token+'?op=poll&id='+encodeURIComponent(id),
   {cache:'no-store'});
  if(response.status===403||response.status===409){
   if(current()){
    leaveLive(false);
    scheduleLiveRetry('El anfitrión cambió la emisión. Recuperando la conexión…',900);
    liveState('El anfitrión cambió la emisión. Recuperando la conexión…');
   }
   return;
  }
  if(!response.ok)throw Error('HTTP '+response.status);
  const data=response.data;
  if(!current())return;
  if(!data.active||data.missing){
   leaveLive(true);
   if(data.active&&!liveOptedOut){
    scheduleLiveRetry('Recuperando la conexión del directo…',900);
   }else liveState('El directo terminó. Vuelve a entrar cuando el anfitrión comparta pantalla.');
   return;
  }
  if(data.answer&&!liveAnswerSet){
   await peer.setRemoteDescription({type:'answer',sdp:atob(data.answer)});
   if(!current())return;
   liveAnswerSet=true;
   for(const ice of livePendingRemote){
    if(!current())return;
    await peer.addIceCandidate(ice).catch(()=>{});
   }
   livePendingRemote=[];
  }
  if(Array.isArray(data.candidates)){
   for(const candidate of data.candidates){
    if(!current())return;
    const ice={candidate:atob(candidate.data),sdpMid:candidate.mid||null,
     sdpMLineIndex:Number(candidate.line)};
    if(liveAnswerSet)await peer.addIceCandidate(ice).catch(()=>{});
    else if(livePendingRemote.length<128)livePendingRemote.push(ice);
   }
  }
  if(current()&&data.connected&&!liveReceivedFirstFrame)
   liveState('● Conectado · preparando primera imagen…');
 }catch(e){if(current())liveState('Sin señalización LIVE: '+String(e.message||e));}
 finally{if(current())livePolling=false}
}
function enableLiveAudio(){
 // Never create an audio pipeline merely because the host started streaming.
 if(liveAudioCtx){
  if(liveAudioCtx.state!=='running')liveAudioCtx.resume().catch(()=>{});
  return;
 }
 try{
  const Ctor=window.AudioContext||window.webkitAudioContext;
  if(Ctor){liveAudioCtx=new Ctor({sampleRate:48000});liveAudioCtx.resume().catch(()=>{});}
 }catch(e){liveAudioCtx=null}
}
async function joinLive(automatic=false){
 if(!pageActive)return;
 if(livePc){
  if(!automatic){
   if(['failed','disconnected','closed'].includes(livePc.connectionState)){
    leaveLive(true);
    return joinLive(false);
   }
   const peer=livePc,generation=liveGeneration;
   const current=()=>pageActive&&livePc===peer&&liveGeneration===generation;
   enableLiveAudio();
   liveVideo.muted=false;
   // Android WebView/audio autoplay policies require a receiver gesture.
   if(liveAudioCtx&&liveAudioCtx.state!=='running')liveAudioCtx.resume().catch(()=>{});
   try{await liveVideo.play();if(current())liveState('● Imagen activa · sonido desbloqueado en este dispositivo')}
   catch(e){if(current()){liveVideo.muted=true;liveState('Toca de nuevo Activar sonido; el navegador bloqueó el audio')}}
   if(current())el('liveJoin').textContent='🔊 Activar sonido';
  }
  return;
 }
 if(liveJoining)return;
 if(typeof window.RTCPeerConnection!=='function'){
  liveState('Este navegador no permite recibir WebRTC. Actualiza Chrome o Android System WebView.');return;
 }
 liveJoining=true;
 liveVideo.muted=true; // Always paint video muted first, including manual reentry.
 livePeerId='live'+Date.now().toString(36)+Math.random().toString(36).slice(2,16);
 const attempt=++liveGeneration,previousLeave=liveLeavePending;
 // Audio becomes available only after a separate explicit receiver tap.
 liveAudioNextAt=0;
 liveAnswerSet=false;liveOfferAccepted=false;livePendingLocal=[];livePendingRemote=[];
 const id=livePeerId;
 let pc;
 try{pc=new window.RTCPeerConnection({iceServers:[]})}
 catch(e){
  liveJoining=false;
  scheduleLiveRetry('WebRTC no disponible en este receptor: '+String(e.message||e));
  return;
 }
 livePc=pc;
 let videoFrameWatcherStarted=false;
 const current=()=>liveGeneration===attempt&&livePc===pc&&livePeerId===id;
 liveJoinStartedAt=Date.now();liveReceivedFirstFrame=false;liveMissingFrameWarned=false;
 liveLastFrameAt=0;
 liveFrame.classList.remove('cover');el('liveFit').textContent='▣ Rellenar (recorta)';
 el('liveJoin').textContent='🔊 Activar sonido';
 el('liveLeave').hidden=false;liveState('Negociando conexión local…');
 try{
  pc.addTransceiver('video',{direction:'recvonly'});
 }catch(e){
  leaveLive(false);
  scheduleLiveRetry('El navegador no pudo preparar el vídeo. Reintentando conexión…');
  return;
 }
 // Audio and the experimental PCM channel are optional. A browser rejecting
 // them must not make the VIDEO receiver disappear on refresh.
 try{pc.addTransceiver('audio',{direction:'recvonly'})}catch(e){}
 if(typeof pc.createDataChannel==='function')try{
  const pcm=pc.createDataChannel('cz-internal-pcm',{ordered:false,maxRetransmits:0});
  liveAudioChannel=pcm;
  pcm.binaryType='arraybuffer';
  pcm.onmessage=event=>{if(current())playLiveInternalPcm(event.data)};
 }catch(e){}
 pc.ontrack=event=>{
  if(!current())return;
  // Keep the receiver's media stream stable when separate audio/video tracks arrive.
  if(typeof window.MediaStream==='function'&&event.track){
   const stream=liveVideo.srcObject||new window.MediaStream();
   if(!stream.getTracks().some(track=>track.id===event.track.id)){
    for(const track of stream.getTracks())if(track.kind===event.track.kind&&track.readyState==='ended')stream.removeTrack(track);
    stream.addTrack(event.track);
   }
   if(liveVideo.srcObject!==stream)liveVideo.srcObject=stream;
  }else if(event.streams&&event.streams[0])liveVideo.srcObject=event.streams[0];
  liveVideo.hidden=false;liveFrame.hidden=false;
  updateLiveLayout();
  liveVideo.play().catch(()=>{if(current())liveState('Imagen recibida. Pulsa Activar sonido para permitir la reproducción aquí.')});
  // A painted frame is stronger evidence than an established ICE connection.
  if(!videoFrameWatcherStarted&&typeof liveVideo.requestVideoFrameCallback==='function'){
   videoFrameWatcherStarted=true;
   const watchFrames=()=>{
    if(!current())return;
    liveFrameCallbackId=liveVideo.requestVideoFrameCallback((_,meta)=>{
     if(!current())return;
     liveFrameCallbackId=null;
     if(meta&&meta.presentedFrames>0){
      const first=!liveReceivedFirstFrame;
      liveReceivedFirstFrame=true;liveMissingFrameWarned=false;
      liveAutoAttempts=0;liveAutoRetryAt=0;
      liveLastFrameAt=Date.now();
      if(first)liveState(liveVideo.muted?'● Pantalla visible. Toca Activar sonido si lo necesitas.':'● Pantalla y sonido disponibles');
     }
     watchFrames();
    });
   };
   watchFrames();
  }
 };
 pc.onicecandidate=event=>{
  if(!event.candidate||!current())return;
  if(!liveOfferAccepted){if(livePendingLocal.length<128)livePendingLocal.push(event.candidate);}
  else sendLiveCandidate(event.candidate,id);
 };
 pc.onconnectionstatechange=()=>{
  if(!current())return;
  const state=pc.connectionState;
  if(state==='connected'){
   liveState('● Conectado. '+(liveVideo.videoWidth?'Imagen recibida':'Esperando imagen…'));
  }
  if(state==='failed'||state==='disconnected')
   liveState('No llega la imagen: comprueba la misma Wi-Fi, el aislamiento de dispositivos y pulsa Reconectar.');
  if((state==='failed'||state==='disconnected')&&!liveOptedOut&&liveReconnectTimer===null)
   liveReconnectTimer=setTimeout(()=>{
    liveReconnectTimer=null;
    if(current()&&['failed','disconnected'].includes(pc.connectionState)){
     leaveLive(true);
     scheduleLiveRetry('Recuperando la conexión de pantalla…',1000);
    }
   },state==='disconnected'?3000:900);
  if(state==='connected'&&liveReconnectTimer!==null){
   clearTimeout(liveReconnectTimer);liveReconnectTimer=null;
  }
 };
 try{
  // Release the previous receiver before opening a replacement; cap LAN wait.
  await Promise.race([previousLeave,new Promise(resolve=>setTimeout(resolve,700))]);
  if(!current())return;
  const offer=await pc.createOffer();
  if(!current())return;
  await pc.setLocalDescription(offer);
  if(!current())return;
  // A reload may lose the old tab's keepalive "leave" request. Ask the host
  // to reclaim ONLY this tab's previous viewer slot before allocating a new
  // WebRTC peer. Never revoke the running MediaProjection or another PIN session.
  const previous=saved('cz_live_peer_'+token);
  const offerData={action:'offer',id,data:btoa(offer.sdp)};
  if(/^[a-zA-Z0-9_-]{16,64}$/.test(previous)&&previous!==id)
   offerData.previous=previous;
  await livePost(offerData);
  if(!current()){
   // A late host reply must not resurrect a session after the guest left.
   livePost({action:'leave',id},true).catch(()=>{});
   return;
  }
  remember('cz_live_peer_'+token,id);
  liveOfferAccepted=true;
  for(const candidate of livePendingLocal){if(current())sendLiveCandidate(candidate,id);}
  livePendingLocal=[];
  livePollTimer=setInterval(pollLive,450);
  pollLive();
 }catch(e){
  if(current()){
   leaveLive(true);
   scheduleLiveRetry('No se pudo recibir la pantalla: '+String(e.message||e)+'. Reintentando por Wi-Fi.',1200);
  }
 }finally{if(current())liveJoining=false}
}
function leaveLive(send=true){
 const id=livePeerId;
 ++liveGeneration;liveJoining=false;livePolling=false;
 if(liveReconnectTimer!==null){clearTimeout(liveReconnectTimer);liveReconnectTimer=null}
 if(livePollTimer!==null){clearInterval(livePollTimer);livePollTimer=null}
 if(liveFrameCallbackId!==null&&typeof liveVideo.cancelVideoFrameCallback==='function'){
  try{liveVideo.cancelVideoFrameCallback(liveFrameCallbackId)}catch(e){}
 }
 liveFrameCallbackId=null;
 if(liveAudioChannel){liveAudioChannel.onmessage=null;try{liveAudioChannel.close()}catch(e){}liveAudioChannel=null;}
 if(livePc){try{livePc.close()}catch(e){}livePc=null}
 if(liveAudioCtx){try{liveAudioCtx.close()}catch(e){}liveAudioCtx=null;}
 liveAudioNextAt=0;
 liveVideo.pause();liveVideo.srcObject=null;liveVideo.hidden=true;liveFrame.hidden=true;
 if(document.fullscreenElement===liveSection&&document.exitFullscreen)
  document.exitFullscreen().catch(()=>{});
 liveClearTheater();
 // A later LIVE session must never inherit the previous crop or rotation.
 liveRotation=0;
 el('liveViewOptions').open=false;
 liveFrame.classList.remove('manual-rotate');
 liveFrame.classList.remove('cover');
 el('liveRotate').textContent='↻ Girar 90°';
 el('liveRotate').setAttribute('aria-pressed','false');
 el('liveFit').textContent='▣ Rellenar (recorta)';
 el('liveFit').setAttribute('aria-pressed','false');
 if(liveFrame.style){
  liveFrame.style.aspectRatio='16/9';
  if(liveFrame.style.setProperty)liveFrame.style.setProperty('--live-aspect','1.777778');
 }
 liveAnswerSet=false;liveOfferAccepted=false;livePeerId='';
 liveJoinStartedAt=0;liveReceivedFirstFrame=false;liveLastFrameAt=0;
 livePendingRemote=[];livePendingLocal=[];liveRtcStats='—';rtcSample=null;rtcSampleAt=0;
 rtcStatsBusy=false;
 el('liveJoin').textContent='▶ Ver pantalla en directo';
 el('liveLeave').hidden=true;
 if(send&&id)liveLeavePending=livePost({action:'leave',id},true).catch(()=>{});
 return liveLeavePending;
}
liveVideo.ontimeupdate=()=>{
 // Fallback for browsers that have no requestVideoFrameCallback API.
 if(livePc&&liveVideo.videoWidth>0&&
    typeof liveVideo.requestVideoFrameCallback!=='function'){
  liveLastFrameAt=Date.now();liveReceivedFirstFrame=true;
 }
};
liveVideo.onloadeddata=()=>{
 if(livePc&&liveVideo.videoWidth>0){
  liveReceivedFirstFrame=true;liveMissingFrameWarned=false;
  liveAutoAttempts=0;liveAutoRetryAt=0;
  liveLastFrameAt=Date.now();
  liveState(liveVideo.muted?'● Imagen recibida. Toca Activar sonido si lo necesitas.':'● Pantalla y sonido disponibles');
  updateLiveLayout();
 }
};
el('liveJoin').onclick=()=>{
 liveOptedOut=false;remember('cz_live_optout_'+token,'0');liveAutoAttempts=0;liveAutoRetryAt=0;
 return joinLive(false);
};
el('liveLeave').onclick=()=>{liveOptedOut=true;remember('cz_live_optout_'+token,'1');remember('cz_live_peer_'+token,'');leaveLive();liveState('Has salido del directo. Pulsa Ver pantalla si quieres volver a entrar.');};
async function sampleRtcStats(){
 if(!roomDiagnostics.isOpen()||!livePc||rtcStatsBusy||Date.now()-rtcSampleAt<1500)return;
 const peer=livePc;
 rtcStatsBusy=true;rtcSampleAt=Date.now();
 try{
  let details=[];
  const report=await peer.getStats();
  if(peer!==livePc)return;
  report.forEach(s=>{
   if(s.type==='inbound-rtp'&&(s.kind==='video'||s.mediaType==='video')){
    let measured='—';
    if(Number.isFinite(s.bytesReceived)&&Number.isFinite(s.timestamp)){
     if(rtcSample&&rtcSample.ssrc===s.ssrc&&s.timestamp>rtcSample.time&&
        s.bytesReceived>=rtcSample.bytes){
      measured=Math.round((s.bytesReceived-rtcSample.bytes)*8/(s.timestamp-rtcSample.time))+' kbps';
     }
     rtcSample={ssrc:s.ssrc,time:s.timestamp,bytes:s.bytesReceived};
    }
    details=['Tráfico recibido: '+measured,
     'FPS: '+(Number.isFinite(s.framesPerSecond)?Math.round(s.framesPerSecond):'—'),
     'Pérdidas: '+(s.packetsLost??'—'),
     'Jitter: '+(Number.isFinite(s.jitter)?Math.round(s.jitter*1000)+' ms':'—')];
   }
  });
  liveRtcStats=details.join(' · ')||'—';
 }catch(e){if(peer===livePc)liveRtcStats='No disponible'}
 finally{if(peer===livePc)rtcStatsBusy=false}
}
