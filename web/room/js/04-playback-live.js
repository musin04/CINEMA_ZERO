// Internal audio is optional PCM16 mono 48k over the authenticated RTC
// DataChannel. It is not an RTP audio track, and cannot bypass Android's
// capture restrictions or guarantee A/V sync on all browsers.
function playLiveInternalPcm(raw){
 const ctx=liveAudioCtx;
 if(liveVideo.paused||liveVideo.muted||liveVideo.volume===0||!ctx||ctx.state!=='running'||!(raw instanceof ArrayBuffer))return;
 const length=raw.byteLength>>>1;
 if(!length||length>4096||raw.byteLength%2)return;
 const decoded=ctx.createBuffer(1,length,48000);
 const samples=decoded.getChannelData(0),pcm=new DataView(raw);
 const volume=Number.isFinite(liveVideo.volume)?Math.max(0,Math.min(1,liveVideo.volume)):1;
 for(let i=0;i<length;i++)samples[i]=pcm.getInt16(i*2,true)/32768*volume;
 const now=ctx.currentTime;
 if(liveAudioNextAt<now+0.025||liveAudioNextAt>now+0.32)
  liveAudioNextAt=now+0.08;
 const output=ctx.createBufferSource();
 output.buffer=decoded;output.connect(ctx.destination);
 try{output.start(liveAudioNextAt)}catch(e){return}
 liveAudioNextAt+=decoded.duration;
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
  pcm.binaryType='arraybuffer';
  pcm.onmessage=event=>{if(current())playLiveInternalPcm(event.data)};
 }catch(e){}
 pc.ontrack=event=>{
  if(!current())return;
  if(event.streams&&event.streams[0])liveVideo.srcObject=event.streams[0];
  else{
   let stream=liveVideo.srcObject;
   if(!stream&&typeof window.MediaStream==='function')stream=new window.MediaStream();
   if(stream&&stream.addTrack){stream.addTrack(event.track);liveVideo.srcObject=stream}
  }
  liveVideo.hidden=false;liveFrame.hidden=false;
  updateLiveLayout();
  liveVideo.play().catch(()=>{if(current())liveState('Imagen recibida. Pulsa Activar sonido para permitir la reproducción aquí.')});
  // A painted frame is stronger evidence than an established ICE connection.
  if(!videoFrameWatcherStarted&&typeof liveVideo.requestVideoFrameCallback==='function'){
   videoFrameWatcherStarted=true;
   const watchFrames=()=>{
    if(!current())return;
    liveVideo.requestVideoFrameCallback((_,meta)=>{
     if(!current())return;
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
  if(!liveOfferAccepted)livePendingLocal.push(event.candidate);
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
 if(!diagOpen||!livePc||rtcStatsBusy||Date.now()-rtcSampleAt<1500)return;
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
function localState(){
 if(currentScreen==='companion')return 'ready';
 if(mediaError)return 'error';
 if(localEnded)return 'ready';
 if(localBlocked)return 'blocked';
 if(!mediaReady)return 'loading';
 if(joined&&!pausedNow())return 'playing';
 return localVerified?'ready':'loading';
}
function activationPresentation(s){
 if(s.companion||s.ended)return {hidden:true};
 if(s.error){
  if(!['mp4','webm','hls','dash','youtube'].includes(s.format))
   return {hidden:false,disabled:true,state:'error',title:'Este dispositivo no admite el vídeo',hint:'Prueba en la aplicación Android o pide al anfitrión otro formato.',label:'Vídeo no compatible'};
  return {hidden:false,disabled:!s.authorized,state:'error',title:'No se pudo reproducir el vídeo',hint:'Reintenta aquí sin interrumpir la sala. Si persiste, pide ayuda al anfitrión.',label:'↻ Reintentar vídeo'};
 }
 if(!s.ready)return {hidden:false,disabled:true,state:'loading',title:'Preparando vídeo…',hint:'El contenido aparecerá cuando esté listo.',label:'Esperando vídeo…'};
 if(s.blocked)return {hidden:false,disabled:!s.authorized,state:'activate',title:'Toca para ver el vídeo',hint:'Tu navegador necesita permiso para iniciar imagen y sonido.',label:'▶ Activar aquí'};
 if(s.verified)return {hidden:true};
 return {hidden:false,disabled:!s.authorized,state:'activate',title:'Todo listo para ver juntos',hint:'Activa imagen y sonido una vez en cada teléfono.',label:'▶ Empezar a ver'};
}
function activationPanel(){
 const card=el('activateCard'),cta=el('activateNow'),title=el('activateTitle'),hint=el('activateHint');
 const view=activationPresentation({companion:currentScreen==='companion',ended:localEnded||!!lastState?.ended,error:!!mediaError,format,ready:mediaReady,blocked:localBlocked,verified:localVerified,authorized:roomAuthorized});
 if(card.hidden!==view.hidden)card.hidden=view.hidden;
 if(view.hidden)return;
 if(cta.disabled!==view.disabled)cta.disabled=view.disabled;
 if(card.getAttribute('data-state')!==view.state)card.setAttribute('data-state',view.state);
 setTextIfChanged(title,view.title);setTextIfChanged(hint,view.hint);setTextIfChanged(cta,view.label);
}
function sendPresence(force=false){
 if(!roomAuthorized||!pageActive)return Promise.resolve(false);
 if(presenceBusy){if(force)presencePending=true;return presenceFlight||Promise.resolve(false)}
 const now=Date.now();
 if(!force&&now-lastPresenceAt<2600)return Promise.resolve(false);
 lastPresenceAt=now;presenceBusy=true;
 const epoch=pageEpoch;
 const flight=(async()=>{
  try{
   const body=new URLSearchParams({id:presenceId,status:localState(),name:displayName,caps:browserCapabilities()});
   const result=await roomJson('/api/presence/'+token,{
    method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',
     'X-Cinema-Control':'1','X-Cinema-Owner':isHost?ownerKey:''},
    body,credentials:'same-origin',cache:'no-store'
   },false);
   return result.ok&&epoch===pageEpoch&&pageActive&&roomAuthorized;
  }catch(e){return false}
 })();
 presenceFlight=flight;
 flight.then(()=>{
  if(epoch!==pageEpoch||presenceFlight!==flight)return;
  presenceBusy=false;presenceFlight=null;
  if(presencePending){presencePending=false;sendPresence(true)}
 });
 return flight;
}
function reportPlayback(){
 activationPanel();
 sendPresence(true);
}
function onPlaybackConfirmed(){
 if(localEnded||(lastState&&lastState.ended)){
  pausedLocal();
  sendPresence(true);
  return;
 }
 localVerified=true;localBlocked=false;
 if(primePending && !(lastState&&lastState.playing)){
  primePending=false;
  pausedLocal();
  show('Dispositivo preparado. Esperando Reproducir para todos.');
 }else{
  primePending=false;
  show('Vídeo confirmado en este móvil · sincronización activa.');
 }
 reportPlayback();
}
function playbackBlocked(message){
 localBlocked=true;localVerified=false;primePending=false;
 show(message||'Este móvil necesita que pulses Reproducir para autorizar audio y vídeo.',true);
 reportPlayback();
}
/**
 * A finite video has a terminal state. Stop the authoritative LAN clock once,
 * never auto-seek / play past duration, and require an explicit replay action.
 */
function finishLocal(force=false){
 const d=durationNow();
 if(!Number.isFinite(d)||d<=0||d===Infinity)return;
 // YouTube can deliver a delayed ENDED from the previous playback while
 // the new replay is already at the beginning. Never finish a fresh revision.
 // Shorts need a proportional tolerance because they may be just seconds long.
 const margin=Math.min(2,Math.max(.35,d*.12));
 if(!force&&lastState&&!lastState.ended&&lastState.position<d-margin){
  return;
 }
 if(!localEnded){
  localEndRevision=lastState&&Number.isSafeInteger(lastState.revision)?lastState.revision:lastRevision;
  localEnded=true;primePending=false;
  pausedLocal();
  el('play').textContent='↺ Reproducir de nuevo';
  el('partyState').textContent='✓ Vídeo finalizado';
  el('activateCard').hidden=true;
  updateProgress();
  show('Vídeo terminado. El bucle está desactivado; pulsa Reproducir de nuevo.',false);
  sendPresence(true);
 }
 if(!lastState||lastState.ended||!lastState.playing)return;
 if(!controlSourceContext(lastState)){poll(true);return;}
 if(endReportedRevision===lastState.revision)return;
 endReportedRevision=lastState.revision;
 command('end',d,lastState.revision);
}
function stamp(time){
 if(!Number.isFinite(time))return '--:--';
 const sec=Math.floor(Math.max(0,time));
 const hour=Math.floor(sec/3600),min=Math.floor((sec%3600)/60),seconds=sec%60;
 const clock=String(min).padStart(2,'0')+':'+String(seconds).padStart(2,'0');
 return hour>0?String(hour)+':'+clock:clock;
}
function show(text,warn=false){
 if(mediaError&&!warn)return;
 setTextIfChanged(statusText,text);status.classList.toggle('warn',warn);
 status.classList.toggle('cinema-ready',!warn&&roomAuthorized&&mediaReady&&joined);
}
function setMediaError(text){
 mediaError=text;
 show(text,true);activationPanel();
}
function timeNow(){
 try{return isYouTube?(yt&&mediaReady?yt.getCurrentTime()||0:0):(video.currentTime||0)}
 catch(e){return 0}
}
function durationNow(){
 try{return isYouTube?(yt&&mediaReady?yt.getDuration()||0:0):video.duration}
 catch(e){return 0}
}
function liveNow(){const d=durationNow();return !Number.isFinite(d)||d===Infinity}
function pausedNow(){
 if(isYouTube){try{return !(yt&&mediaReady&&yt.getPlayerState()===1)}catch(e){return true}}
 return video.paused;
}
function playingLocal(){
 if(!pageActive||!roomAuthorized||currentScreen==='companion'||!mediaReady||mediaError||localEnded||(lastState&&lastState.ended))return;
 if(isYouTube){
  try{yt.playVideo()}catch(e){playbackBlocked('YouTube no ha permitido iniciar el vídeo. Toca Activar aquí.');}
  return;
 }
 const generation=sourceGeneration,epoch=pageEpoch,attempt=++playAttempt;
 const current=()=>generation===sourceGeneration&&epoch===pageEpoch&&attempt===playAttempt&&pageActive&&roomAuthorized&&currentScreen!=='companion'&&!isYouTube;
 video.play().then(()=>{
  if(current()&&!video.paused)onPlaybackConfirmed();
 }).catch(error=>{
  if(!current()||error?.name==='AbortError')return;
  if(error?.name==='NotSupportedError'){setMediaError('El navegador no admite esta fuente.');return;}
  playbackBlocked('El navegador no ha permitido iniciar el vídeo. Toca Activar aquí.');
 });
}
function pausedLocal(){
 ++playAttempt;
 if(!mediaReady)return;
 if(isYouTube){try{yt.pauseVideo()}catch(e){};return}
 video.pause();
}
function seekLocal(position){
 if(!mediaReady)return;
 const pos=Math.max(0,Number.isFinite(position)?position:0);
 if(isYouTube){try{yt.seekTo(pos,true)}catch(e){};return}
 try{video.currentTime=pos}catch(e){}
}
function limitTime(t){
 if(!Number.isFinite(t))return 0;
 const d=durationNow();
 return Math.max(0,Number.isFinite(d)&&d>0?Math.min(t,d):t);
}
function updateCinemaTransport(){
 // Keep original Play/Pause handlers and owner permissions; only the visible icon changes.
 const pause=el('pause'),play=el('play');
 const showPause=!!(roomControlsAllowed()&&mediaReady&&!localEnded&&!lastState?.ended&&
  lastState?.playing&&!pausedNow()&&!pause.disabled);
 const wasPause=stage.classList.contains('cinema-pause-visible');
 if(wasPause!==showPause){
  const previous=showPause?play:pause,next=showPause?pause:play;
  const transfer=document.activeElement===previous;
  stage.classList.toggle('cinema-pause-visible',showPause);
  if(transfer&&!next.disabled&&typeof next.focus==='function')next.focus({preventScroll:true});
 }
 const label=localEnded||lastState?.ended?'Reproducir de nuevo':
  !roomControlsAllowed()&&!lastState?.playing?'Cómo reproducir':'Reproducir';
 if(play.getAttribute('aria-label')!==label)play.setAttribute('aria-label',label);
 const center=el('cinemaCenterPlay');
 setTextIfChanged(center,showPause?'Ⅱ':'▶');
 const centerLabel=showPause?'Pausar':label;
 if(center.getAttribute('aria-label')!==centerLabel)center.setAttribute('aria-label',centerLabel);
 center.disabled=showPause?pause.disabled:play.disabled;
 const sidePlay=el('cinemaSidePlay');
 if(sidePlay){setTextIfChanged(sidePlay,showPause?'Ⅱ':'▶');if(sidePlay.getAttribute('aria-label')!==centerLabel)sidePlay.setAttribute('aria-label',centerLabel);sidePlay.disabled=center.disabled;}
 el('cinemaCenterBack').disabled=el('back').disabled;
 el('cinemaCenterForward').disabled=el('forward').disabled;
}
function paintCinemaProgress(position,duration){
 const ratio=Number.isFinite(duration)&&duration>0?Math.max(0,Math.min(100,position/duration*100)):0;
 const fill=ratio.toFixed(2)+'%';
 if(seek.style&&typeof seek.style.setProperty==='function'&&seek.style.getPropertyValue?.('--cinema-progress')!==fill)
  seek.style.setProperty('--cinema-progress',fill);
}
function updateProgress(){
 updateCinemaTransport();
 const d=durationNow(),finite=Number.isFinite(d);
 cinemaPaintAmbient();
 if(dragging&&seekGesture&&!seekGestureCurrent(seekGesture,seekContext()))dragging=false;
 const position=dragging?Number(seek.value):localEnded&&finite?d:timeNow();
 paintCinemaProgress(position,d);
 const inlineVolume=el('imperialInlineVolume');
 if(inlineVolume){inlineVolume.disabled=isYouTube?!(yt&&typeof yt.setVolume==='function'):!mediaReady;if(document.activeElement!==inlineVolume){const v=isYouTube?(yt&&typeof yt.getVolume==='function'?yt.getVolume():100):Math.round((Number.isFinite(video.volume)?video.volume:1)*100);if(inlineVolume.value!==String(v))inlineVolume.value=String(v);}}
 renderImperialPins(d);
 setTextIfChanged(el('elapsed'),stamp(position));
 setTextIfChanged(el('duration'),finite?stamp(d):'EN DIRECTO');
 const aspect=video.videoWidth>0&&video.videoHeight>0?video.videoWidth/video.videoHeight:16/9;
 if(stage.style&&stage.style.setProperty&&stage.style.getPropertyValue?.('--cinema-source-aspect')!==String(aspect))stage.style.setProperty('--cinema-source-aspect',String(aspect));
 const resolution=el('cinemaResolution');resolution.hidden=isYouTube||!video.videoHeight;
 if(!resolution.hidden)setTextIfChanged(resolution,String(video.videoHeight)+'p');
 const canSeek=finite&&d>0&&mediaReady;
 el('cinemaTimePreview').hidden=!dragging||!canSeek;
 if(dragging&&canSeek){const hint=el('cinemaTimePreview');setTextIfChanged(hint,stamp(position));hint.style.setProperty('--preview-position',(Math.max(0,Math.min(1,position/d))*100)+'%');}
 const disabled=!canSeek||!roomControlsAllowed();
 if(seek.disabled!==disabled)seek.disabled=disabled;
 if(canSeek){
  const max=String(d);
  if(seek.max!==max)seek.max=max;
  if(!dragging){
   const value=String(Math.min(d,Math.max(0,Math.round(position*10)/10)));
   if(seek.value!==value)seek.value=value;
  }
 }
}
function setSourceInfo(){
 el('externalLink').hidden=true;
 quality.hidden=format!=='hls';
 if(isYouTube){
  el('source').textContent='YouTube · reproductor oficial';
  el('mode').textContent='Internet compartido en todos los dispositivos';
  el('modeChip').textContent='YOUTUBE';
  el('quality').hidden=true;
  el('resolution').textContent='Adaptativa · YouTube';
  el('externalLink').href='https://www.youtube.com/watch?v='+youtubeId;
  el('externalLink').hidden=false;
  el('sourceHelp').textContent='CINEMA ZERO controla la sesión, mientras que YouTube reproduce directamente en cada dispositivo. Puedes usar Reproducir, Pausar, +10 s, −10 s y Modo cine sin perder tus controles.';
  el('sourceNotes').textContent='Los subtítulos de YouTube respetan las preferencias de cada usuario y no podemos desactivarlos de forma universal desde la IFrame API. Si aparecen, utiliza «Ajustar subtítulos en YouTube». Cada invitado necesita Internet compartido.';
  return;
 }
 el('source').textContent=format==='hls'?'Vídeo HLS · calidad adaptativa':
  format==='webm'?'WebM compartido':format==='dash'?'MPEG-DASH adaptativo':
   format==='mkv'?'Matroska MKV · Media3':format==='ts'?'MPEG-TS · Media3':'Vídeo local / MP4';
 el('mode').textContent=format==='hls'?'El anfitrión retransmite los segmentos':'Sin Internet para los invitados';
 el('modeChip').textContent=format==='hls'?'HLS LIVE':format==='dash'?'DASH VOD':
   format==='webm'?'WEBM':format==='mkv'?'MKV':format==='ts'?'MPEG-TS':'MP4 LOCAL';
 if(format==='dash'){
  el('sourceHelp').textContent='MPEG-DASH VOD sin DRM: el anfitrión sirve el manifiesto y segmentos firmados por LAN, sin CDN externo para el invitado.';
  el('mode').textContent='DASH.js local · MPD y segmentos firmados';
 }else if(format==='mkv'||format==='ts'){
  el('sourceHelp').textContent='Contenedor Media3: no se convierte automáticamente ni garantiza compatibilidad en navegadores. Requiere códecs admitidos por el receptor.';
  el('mode').textContent='Conecta un receptor Android Media3';
 }
 if(format!=='hls')el('quality').hidden=true;
}
function ytError(code){
 const message=code===153?'YouTube no ha podido identificar el origen de la página (153). Comprueba Chrome y la red.'
  :code===101||code===150?'Este vídeo no permite reproducción incrustada.'
  :code===100?'Este vídeo es privado, está eliminado o no está disponible.'
  :code===2?'El enlace del vídeo no es válido.'
  :'YouTube ha rechazado la reproducción (error '+code+').';
 setMediaError(message);
}
function initializeYoutube(){
 const generation=sourceGeneration;
 if(!/^[a-zA-Z0-9_-]{11}$/.test(youtubeId)){setMediaError('Identificador YouTube inválido.');return}
 video.hidden=true;ytHolder.hidden=false;
 screen.classList.add('youtube-mode');
 window.onYouTubeIframeAPIReady=function(){
  if(generation!==sourceGeneration)return;
  if(!window.YT||!window.YT.Player){setMediaError('No se pudo cargar la API de YouTube.');return}
  yt=new window.YT.Player('youtubePlayer',{
   width:'100%',height:'100%',videoId:youtubeId,
   // controls=0 and fs=0 are official YouTube IFrame API parameters.
   // Our custom controls remain outside the player, including in Cinema Mode.
   playerVars:{playsinline:1,controls:0,fs:0,disablekb:1,loop:0,rel:0,cc_load_policy:0,hl:'es',origin:window.location.origin},
   events:{
    onReady:event=>{
     if(generation!==sourceGeneration)return;
     mediaReady=true;overlay.hidden=true;
     // Explicitly delegate autoplay if the embedded player has not already requested it.
     try{
      const iframe=event.target.getIframe();
      if(iframe&&iframe.setAttribute)iframe.setAttribute('allow','autoplay; encrypted-media; picture-in-picture; fullscreen');
     }catch(e){}
     updateProgress();activationPanel();poll(true);
    },
    onError:event=>{if(generation===sourceGeneration)ytError(event.data)},
    onAutoplayBlocked:()=>{if(generation===sourceGeneration&&pageActive&&roomAuthorized&&currentScreen!=='companion')playbackBlocked('YouTube o Chrome ha bloqueado el inicio con sonido. Pulsa Activar aquí en este móvil.')},
    onStateChange:event=>{
     if(generation!==sourceGeneration)return;
     updateProgress();
     if(event.data===0){
      // YouTube IFrame API ENDED. Shorts also require this terminal handling.
      finishLocal();
     }else if(event.data===1){
      if(localEnded||(lastState&&lastState.ended)){
       pausedLocal();
       return;
      }
      joined=true;
      onPlaybackConfirmed();
     }else if(event.data===3){
      show('YouTube está cargando datos en este móvil…');
      sendPresence(true);
     }else if(event.data===2&&lastState&&lastState.playing){
      show('Este dispositivo está pausado; toca Activar aquí si no arranca.');
     }
    }
   }
  });
 };
 if(window.YT&&window.YT.Player){
  window.onYouTubeIframeAPIReady();
 }else{
  const js=document.createElement('script');js.src='https://www.youtube.com/iframe_api';
  js.onerror=()=>{if(generation===sourceGeneration)
   setMediaError('No se puede alcanzar YouTube. Comprueba el Internet compartido del móvil.')};
  document.head.appendChild(js);
 }
 setTimeout(()=>{if(!mediaReady&&!mediaError)show('YouTube tarda en responder. Comprueba la Wi-Fi y que el vídeo permita reproducción incrustada.',true)},12000);
}
function initializeHls(){
 const generation=sourceGeneration;
 const master='/hls/'+token+'/master.m3u8'+sourceQuery();
 if(video.canPlayType('application/vnd.apple.mpegurl')){video.src=master;return}
 const js=document.createElement('script');js.src='/vendor/hls.min.js';
 js.onload=()=>{
  if(generation!==sourceGeneration)return;
  if(!window.Hls||!Hls.isSupported()){setMediaError('Este navegador no permite reproducir HLS.');return}
  hls=new Hls({enableWorker:false,capLevelToPlayerSize:true,lowLatencyMode:false,maxBufferLength:30});
  hls.on(Hls.Events.MANIFEST_PARSED,(_,data)=>{
   if(generation!==sourceGeneration)return;
   quality.replaceChildren(new Option('Calidad automática','-1'));
   data.levels.forEach((level,i)=>quality.add(new Option((level.height?level.height+'p':'Pista '+(i+1))+' · '+Math.round((level.bitrate||0)/1000)+' kb/s',String(i))));
   mediaReady=true;overlay.hidden=true;updateProgress();activationPanel();poll(true);
  });
  hls.on(Hls.Events.ERROR,(_,data)=>{
   if(generation===sourceGeneration&&data.fatal){setMediaError('No se pudo reproducir HLS ('+data.details+').')}
  });
  hls.loadSource(master);hls.attachMedia(video);
 };
 js.onerror=()=>{if(generation===sourceGeneration)setMediaError('La biblioteca HLS no está disponible en esta APK.')};
 document.head.appendChild(js);
}
function initializeDash(){
 const generation=sourceGeneration;
 const url='/dash/'+token+'/master.mpd'+sourceQuery();
 if(!(window.MediaSource||window.ManagedMediaSource)){
  setMediaError('Este navegador no admite DASH Media Source; usa el receptor Android con Media3.');return;
 }
 const js=document.createElement('script');js.src='/vendor/dash.min.js';
 js.onload=()=>{
  if(generation!==sourceGeneration)return;
  try{
   if(!window.dashjs||!window.dashjs.MediaPlayer)throw Error('DASH.js no está disponible');
   dash=window.dashjs.MediaPlayer().create();
   const events=window.dashjs.MediaPlayer.events||{};
   if(events.ERROR)dash.on(events.ERROR,data=>{
    if(generation===sourceGeneration)
     setMediaError('DASH no reproducible: '+String(data&&data.error?data.error:'revisa pistas y red'));
   });
   dash.initialize(video,url,false);
   show('Preparando DASH VOD a través del servidor local…');
  }catch(e){dash=null;setMediaError('No se pudo abrir DASH: '+String(e.message||e));}
 };
 js.onerror=()=>{if(generation===sourceGeneration)setMediaError('DASH.js no incluido en esta compilación.')};
 document.head.appendChild(js);
}
function browserCapabilities(){
 const check=mime=>{
  try{return String(video.canPlayType(mime)||'no').replace(/[^a-z]/gi,'').slice(0,10)||'no'}
  catch(e){return 'no'}
 };
 return ['mp4='+check('video/mp4; codecs="avc1.42E01E, mp4a.40.2"'),
  'webm='+check('video/webm; codecs="vp8, vorbis"'),
  'hls='+(video.canPlayType('application/vnd.apple.mpegurl')?'native':'js'),
  'dash='+(window.MediaSource||window.ManagedMediaSource?'mse':'no'),
  'device='+(currentScreen==='companion'?'tablet':'browser')].join(',');
}
function initialize(){
 setSourceInfo();
 if(isYouTube){initializeYoutube();return}
 if(format==='hls'){initializeHls();return}
 if(format==='dash'){initializeDash();return}
 if(format==='mkv'||format==='ts'){
  setMediaError('El contenedor '+format.toUpperCase()+' no se reproduce de forma fiable en este navegador. Conecta un receptor Android Media3 que admita sus códecs.');
  el('sourceNotes').textContent='Esta fuente se entrega sin conversión. Para MKV/TS los receptores Media3 pueden funcionar según los códecs; en un navegador utiliza MP4/WebM compatibles.';
  return;
 }
 if(format==='mp4'||format==='webm'){
  video.src='/media/'+token+sourceQuery();return;
 }
 setMediaError('Formato multimedia no reconocido por este dispositivo.');
}

/**
 * Change sources on the existing LAN page, without sharing private CDN URLs.
 * A source ID changes only for an actual next/previous/remove-active event.
 */
function switchSource(next,reload=false){
 if(!next||!Number.isSafeInteger(next.id))return;
 if(activeSourceId===next.id&&!reload)return;
 cinemaAmbientAt=0;cinemaAmbientDisabled=false;cinemaAmbientCanvas=null;cinemaDriftMs=null;
 cinemaAmbientFrame=-1;
 stage.style.setProperty('--cinema-ambient','transparent');
 // The client loaded an exact source ID in its HTML. If the server has
 // switched since the page was rendered, it MUST rebuild the decoder.
 activeSourceId=next.id;
 sourceGeneration++;
 const previouslyVerified=localVerified;
 if(hls){try{hls.destroy()}catch(e){}hls=null}
 if(dash){try{dash.reset()}catch(e){}dash=null}
 if(yt&&typeof yt.destroy==='function'){try{yt.destroy()}catch(e){}}
 yt=null;
 if(video.pause)try{video.pause()}catch(e){}
 if(typeof video.removeAttribute==='function')video.removeAttribute('src');
 if(typeof video.load==='function')try{video.load()}catch(e){}
 video.src='';
 video.currentTime=0;
 if(ytHolder.replaceChildren&&document.createElement){
  const holder=document.createElement('div');holder.id='youtubePlayer';
  ytHolder.replaceChildren(holder);
 }
 ytHolder.hidden=true;video.hidden=false;
 screen.classList.remove('youtube-mode');
 format=String(next.format||'mp4');
 youtubeId=String(next.youtubeId||'');
 isYouTube=format==='youtube';
 mediaReady=false;mediaError=null;localEnded=false;
 localEndRevision=-1;endReportedRevision=-1;
 primePending=false;
 localBlocked=false;lastPlayCommandAt=0;
 localVerified=previouslyVerified&&!isYouTube;
 overlay.hidden=false;
 quality.replaceChildren(new Option('Calidad auto','-1'));
 resetMediaPolicy();
 video.playbackRate=1;
 if(currentScreen!=='companion')initialize();
 show('Cargando siguiente vídeo: '+String(next.title||'Vídeo'));
}

quality.onchange=()=>{resetMediaPolicy();if(hls)hls.currentLevel=Number(quality.value)};
video.onloadedmetadata=()=>{mediaReady=true;overlay.hidden=true;updateProgress();activationPanel();poll(true)};
video.onplaying=()=>{if(!pageActive||!roomAuthorized||currentScreen==='companion'||isYouTube||!mediaReady)return;onPlaybackConfirmed();updateCinemaTransport()};
video.onpause=()=>updateCinemaTransport();
video.onended=()=>finishLocal();
video.ontimeupdate=updateProgress;
video.onresize=()=>{if(!isYouTube)el('resolution').textContent=video.videoWidth&&video.videoHeight?video.videoWidth+' × '+video.videoHeight:'Según origen'};
video.onerror=()=>{if(!isYouTube)setMediaError('Este dispositivo no puede decodificar la fuente. Comprueba contenedor, códec, MIME y permisos (MP4 H.264/AAC, HLS o DASH VOD sin DRM).')};

function renderCompanion(shared){
 if(!shared)return;
 const people=Array.isArray(shared.participants)?shared.participants:[];
 const tv=people.find(p=>String(p.id)===String(shared.primaryDisplayId||'')&&
  String(p.capabilities||'').includes('device=tv'));
 el('companionTitle').textContent=String(shared.source?.title||'Vídeo sin seleccionar');
 const n=Math.max(0,Math.floor(Number(shared.position)||0));
 el('companionPosition').textContent=
  String(Math.floor(n/3600)).padStart(2,'0')+':'+
  String(Math.floor(n/60)%60).padStart(2,'0')+':'+
  String(n%60).padStart(2,'0');
 el('companionDisplay').textContent=tv?String(tv.name||'Android TV'):
  'Esperando selección del anfitrión';
 el('companionDevices').textContent=people.length+' conectados';
 setTextIfChanged(el('stageDevices'),people.length+' '+(people.length===1?'participante':'participantes'));
 setTextIfChanged(el('cinemaPeopleCount'),String(people.length));
 const allowed=isHost||shared.guestControls===true,playing=shared.playing&&!shared.ended;
 const toggle=el('companionPlay');
 if(toggle.disabled===allowed)toggle.disabled=!allowed;
 for(const id of ['companionBack','companionForward']){
  const button=el(id);
  if(button.disabled===allowed)button.disabled=!allowed;
 }
 setTextIfChanged(toggle,playing?'Ⅱ':'▶');
 toggle.setAttribute('aria-label',playing?'Pausar sala':'Reproducir sala');
}
async function apply(shared,force=false){
 if(!shared||!Number.isFinite(shared.position)||!acceptRoomOrder(shared))return;
 // Check order before any visual or decoder side effects.
 if(Number.isSafeInteger(shared.revision)&&shared.revision<lastRevision)return;
 renderCompanion(shared);
 // Chat may advance without changing the authoritative playback revision.
 renderSocial(shared);
 updateMomentControls(shared);
 // Ignore responses from older polling requests or before END was committed.
 // The logical observation sequence also orders updates within a playback revision.
 if(localEnded&&!shared.ended&&shared.revision<=localEndRevision &&
    (!shared.source||shared.source.id===activeSourceId))return;
 const changedEpoch=Number.isSafeInteger(activeSourceEpoch)&&
  Number.isSafeInteger(shared.sourceEpoch)&&shared.sourceEpoch!==activeSourceEpoch;
 if(Number.isSafeInteger(shared.sourceEpoch))activeSourceEpoch=shared.sourceEpoch;
 const changedSource=shared.source&&activeSourceId!==null&&
  Number.isSafeInteger(shared.source.id)&&(shared.source.id!==activeSourceId||changedEpoch);
 if(shared.source){
  if(currentScreen==='companion'){
   // Update metadata without fetching video or creating a media decoder.
   activeSourceId=shared.source.id;
   format=String(shared.source.format||format);
   youtubeId=String(shared.source.youtubeId||'');
   isYouTube=format==='youtube';
  }else switchSource(shared.source,Boolean(changedEpoch));
 }
 const wasEnded=localEnded;
 lastState=shared;
 compassConfirmedAt=performance.now();
 if(shared.source?.title)setTextIfChanged(el('cinemaSourceTitle'),String(shared.source.title).slice(0,120));
 if(el('cinemaSettingsSheet').open)cinemaRenderDevices();
 const revisionChanged=shared.revision!==lastRevision;
 lastRevision=shared.revision;
 renderPeople(shared);
 renderQueue(shared);
 if(currentScreen==='companion'){
  el('partyState').textContent=shared.playing?'▶ Reproduciendo en la sala':'Ⅱ Sala en pausa';
  return;
 }
 if(changedSource){
  // The new decoder must signal READY before applying the shared playhead.
  sendPresence(true);
  return;
 }
 if(shared.ended){
  // Terminal state must be applied before any drift correction or play attempt.
  localEndRevision=Math.max(localEndRevision,shared.revision);
  localEnded=true;primePending=false;lastPlayCommandAt=0;
  if(mediaReady&&!pausedNow())pausedLocal();
  el('play').textContent='↺ Reproducir de nuevo';
  el('partyState').textContent='✓ Vídeo finalizado';
  el('activateCard').hidden=true;
  updateProgress();
  show('Vídeo terminado. Puedes repetirlo cuando quieras. No se inicia solo.');
  sendPresence(true);
  return;
 }
 if(wasEnded){
  // A stale poll can arrive after an ENDED event or its server acknowledgement.
  // Only a newer server revision can unlock a finished player.
  if(!Number.isSafeInteger(shared.revision)||shared.revision<=localEndRevision){
   el('partyState').textContent='✓ Vídeo finalizado';
   el('play').textContent='↺ Reproducir de nuevo';
   show('Vídeo terminado. Esperando confirmación de la sala.');
   return;
  }
  localEnded=false;endReportedRevision=-1;localEndRevision=-1;
  el('play').textContent='▶ Reproducir';
  if(mediaReady&&!liveNow())seekLocal(limitTime(shared.position));
  activationPanel();
 }
 const connected=Number.isFinite(shared.connected)?shared.connected:0;
 const playingClients=Number.isFinite(shared.playingClients)?shared.playingClients:0;
 const blockedClients=Number.isFinite(shared.blocked)?shared.blocked:0;
 el('peers').textContent=connected+' conectados · '+playingClients+' reproduciendo';
 const herePlaying=mediaReady&&!pausedNow();
 if(!shared.playing){
  el('partyState').textContent='Ⅱ Sala en pausa';
 }else if(herePlaying){
  el('partyState').textContent='▶ Reproduciendo aquí';
 }else if(localBlocked){
  el('partyState').textContent='⚠ Bloqueado en este móvil';
 }else{
  el('partyState').textContent='◷ Este móvil aún no reproduce';
 }
 activationPanel();
 if(!mediaReady){
  if(!mediaError)show('Preparando la fuente de vídeo…');
  return;
 }
 // A completed short/video must never be synchronized to a timestamp beyond
 // its duration. Some YouTube embeds return to frame zero when seekTo(end)
 // is called, causing an infinite first-frames replay loop.
 const d=durationNow();
 if(shared.playing&&joined&&localVerified&&!liveNow()&&
    Number.isFinite(d)&&d>0&&shared.position>d+.45){
  finishLocal(true);
  return;
 }
 // Never seek an unprepared or buffering YouTube iframe on every poll.
 // This was preventing first playback on slower phones by continually
 // resetting the playback buffer before the browser had started the video.
 let youtubeBuffering=false;
 if(isYouTube&&yt&&mediaReady){
  try{youtubeBuffering=yt.getPlayerState()===3}catch(e){}
 }
 if(joined&&localVerified&&!localBlocked&&!youtubeBuffering&&
    !dragging&&Date.now()-localSeekingAt>800&&!liveNow()){
  const target=shared.position+(shared.playing?
   Math.min(.24,Math.max(0,measuredHalfRttMs/1000)):0);
  const drift=target-timeNow(),delta=Math.abs(drift);
  cinemaDriftMs=delta*1000;cinemaDriftAt=Date.now();
  if((force&&delta>1)||delta>1.55||(revisionChanged&&delta>1.05)){
   localSeekingAt=Date.now();
   if(!isYouTube)video.playbackRate=1;
   seekLocal(limitTime(target));
  }else if(!isYouTube&&shared.playing&&!pausedNow()&&delta>.26){
   // Small corrections avoid stuttering caused by constant seeking.
   video.playbackRate=drift>0?1.05:.95;
  }else if(!isYouTube&&video.playbackRate!==1){
   video.playbackRate=1;
  }
 }
 updateProgress();
 if(!shared.playing){
  if(!isYouTube&&video.playbackRate!==1)video.playbackRate=1;
  lastPlayCommandAt=0;
  if(!primePending&&!pausedNow())pausedLocal();
  if(localVerified)show('Listo en este móvil. Esperando reproducción compartida.');
  else show('Prepara este móvil una vez para activar su vídeo y sonido.');
  return;
 }
 if(!joined){
  // Another device cannot activate this browser remotely.
  if(!pausedNow())pausedLocal();
  show('La sala está iniciada. Pulsa Activar aquí para ver y escuchar en este móvil.');
  return;
 }
 if(!localVerified){
  // The YouTube postMessage PLAYING acknowledgement is asynchronous. Never
  // pause an ongoing user-gesture attempt while it is awaiting confirmation.
  if(localBlocked)show('El navegador ha bloqueado el vídeo. Pulsa Activar aquí.',true);
  else if(Date.now()-activationAttemptAt<5500)
   show('Activación solicitada aquí. Confirmando reproducción y audio…');
  else show('Sin confirmación de vídeo en este móvil. Toca Activar aquí.',true);
  return;
 }
 if(localBlocked){
  show('El navegador ha bloqueado el vídeo local. Pulsa Activar aquí.',true);
  activationPanel();
  return;
 }
 if(pausedNow()){
  let buffering=false;
  if(isYouTube)try{buffering=yt.getPlayerState()===3}catch(e){}
  if(buffering){
   show('YouTube está cargando en este móvil…');
  }else if(Date.now()-lastPlayCommandAt>3500){
   lastPlayCommandAt=Date.now();
   playingLocal();
   show('Solicitando inicio de reproducción a este móvil…');
  }else{
   show('Esperando confirmación real del reproductor local…');
  }
  return;
 }
 if(connected>=2&&playingClients>=connected&&blockedClients===0){
  show('Confirmado: '+playingClients+'/'+connected+' dispositivos reproduciendo.');
 }else if(connected>=2){
  show('Reproduciendo aquí · '+playingClients+'/'+connected+' dispositivos confirmados.');
 }else{
  show('Reproduciendo aquí · esperando a otros dispositivos.');
 }
}
try{
 const stored=fragments.get('view')||window.sessionStorage?.getItem('cz_view_'+token)||'player';
 cinemaScreen(stored);
}catch(e){cinemaScreen('player');}
let lastHttpPollAt=0;
async function poll(force=false){
 if(!roomAuthorized||!pageActive||polling)return;
 const epoch=pageEpoch;
 polling=true;const started=performance.now();
 lastHttpPollAt=Date.now();
 try{
  const response=await roomJson('/api/state/'+token,{cache:'no-store'});
  if(epoch!==pageEpoch||!pageActive)return;
  if(response.status===401){
   roomAuthorized=false;isHost=false;compassConfirmedAt=null;
   await enterPrivateRoom(joinPin);
   return;
  }
  if(!response.ok)throw Error('HTTP '+response.status);
  httpFailures=0;
  const shared=response.data;
  const rtt=performance.now()-started;
  if(Number.isFinite(rtt)&&rtt>=0&&rtt<5000){
   measuredHalfRttMs=measuredHalfRttMs?measuredHalfRttMs*.8+rtt*.1:rtt/2;
   latencyPolicy=adaptiveLatencyStep(latencyPolicy,rtt);
  }
  connection.textContent=realtimeOnline?'TIEMPO REAL':'SALA CONECTADA';
  connection.className='connection online';
  if(!realtimeOnline)el('latency').textContent=Math.round(rtt)+' ms · LAN';
  await apply(shared,force);
  sendPresence();
 }catch(e){
  if(epoch!==pageEpoch||!pageActive)return;
  httpFailures=Math.min(8,httpFailures+1);
  // HTTP fallback failure is not a room outage if authenticated push is fresh.
  if(realtimeOnline&&Date.now()-lastRealtimeAt<2600)return;
  connection.textContent='SIN CONEXIÓN';connection.className='connection offline';
  show('Se perdió la conexión con el anfitrión. Comprueba el Wi-Fi.',true);
 }finally{if(epoch===pageEpoch)polling=false}
}
// @room-policy controlSourceContext (generated; edit web/room/policy.cjs)
function controlSourceContext(state){
 const id=state?.source?.id,epoch=state?.sourceEpoch,generation=state?.stateGeneration;
 if(![id,epoch,generation].every(n=>Number.isSafeInteger(n)&&n>0))return null;
 return {controlSource:String(id),controlEpoch:String(epoch),controlGeneration:String(generation)};
}
async function command(action,t,revision=null){
 if(!pageActive||!roomAuthorized){return}
 if(!roomControlsAllowed()){
  show('El anfitrión ha reservado los controles de la sala.',true);return;
 }
 const epoch=pageEpoch,scope=controlSourceContext(lastState);
 if(!scope){show('Actualizando el estado de la sala antes de enviar el control…');poll(true);return;}
 const current=()=>pageActive&&pageEpoch===epoch&&roomAuthorized;
 const sameSource=()=>JSON.stringify(scope)===JSON.stringify(controlSourceContext(lastState));
 try{
  const commandId='cmd'+Date.now().toString(36)+Math.random().toString(36).slice(2,18);
  const data=new URLSearchParams({action:action,time:String(Math.max(0,t)),commandId,...scope});
  if(action==='end'&&Number.isSafeInteger(revision)){
   data.set('revision',String(revision));
  }
  const response=await roomJson('/api/control/'+token,{
   method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',
    'X-Cinema-Control':'1','X-Cinema-Owner':isHost?ownerKey:''},
   body:data,credentials:'same-origin',cache:'no-store'
  });
  if(!current())return;
  if(response.status===409){
   if(sameSource())show('El contenido de la sala ha cambiado. Actualizando…');
   poll(true);return;
  }
  if(!response.ok||!response.data)throw Error('Control no confirmado');
  await apply(response.data,true);
 }catch(e){
  if(current()&&sameSource()){show('No se pudo confirmar el control. Comprobando la sala…',true);poll(true);}
 }
}
function activateHere(){
 if(!roomAuthorized||!pageActive||currentScreen==='companion')return;
 if(mediaError){retryLocalPlayback();return;}
 if(lastState&&lastState.ended){
  show('El vídeo ha terminado. Pulsa Reproducir de nuevo para iniciar otra vez.');
  return;
 }
 if(!mediaReady){
  activationPanel();
  show('El vídeo todavía está cargando. Vuelve a tocar Activar cuando esté preparado.',true);
  return;
 }
 joined=true;localBlocked=false;activationAttemptAt=Date.now();
 overlay.hidden=true;
 if(lastState&&lastState.playing){
  primePending=false;
  if(!liveNow())seekLocal(limitTime(lastState.position));
  playingLocal(); // Direct user gesture, not a request initiated by polling.
  poll(true);
 }else{
  // Prime the browser's audio/video permission with this *local* gesture,
  // then pause on the verified PLAYING event without altering the room.
  primePending=true;
  playingLocal();
  show('Autorizando vídeo y sonido en este dispositivo…');
 }
 activationPanel();
 sendPresence(true);
}
el('join').onclick=activateHere;
el('activateNow').onclick=activateHere;
el('play').onclick=()=>{
 if(mediaError){retryLocalPlayback();return;}
 if(!roomControlsAllowed()&&!lastState?.playing){
  show('La sala está en pausa. El anfitrión puede iniciar el vídeo o darte permiso para controlarlo.',true);
  return;
 }
 if(!mediaReady){activationPanel();show('Vídeo todavía no disponible.',true);return}
 joined=true;localBlocked=false;primePending=false;
 overlay.hidden=true;
 if(localEnded||(lastState&&lastState.ended)){
  // Only this explicit press restarts a completed short/video for everyone.
  command('replay',0);
  return;
 }
 if(lastState&&lastState.playing){
  // Local join must NEVER broadcast the participant's stale playhead.
  if(!liveNow())seekLocal(limitTime(lastState.position));
  playingLocal();
  poll(true);
  return;
 }
 // One shared command starts the room. Other devices that already
 // authorized playback resume; blocked ones show an actionable prompt.
 playingLocal();
 command('play',lastState?lastState.position:timeNow());
};
el('pause').onclick=()=>{
 if(!roomControlsAllowed())return;
 const position=timeNow();pausedLocal();command('pause',position)
};
el('back').onclick=()=>{
 if(!roomControlsAllowed()||liveNow())return;
 const pos=lastState&&lastState.ended?Math.max(0,lastState.position-skipStep):timeNow()-skipStep;
 command('seek',limitTime(pos));
};
el('forward').onclick=()=>{
 if(!roomControlsAllowed()||liveNow()||(lastState&&lastState.ended))return;
 command('seek',limitTime(timeNow()+skipStep));
};
el('jumpStep').onclick=()=>{
 if(!roomControlsAllowed())return;
 skipStep=skipStep===5?10:(skipStep===10?30:5);
 for(const id of ['back','forward','cinemaCenterBack','cinemaCenterForward'])el(id).setAttribute('data-seconds',String(skipStep));
 el('back').textContent=String(skipStep);
 el('forward').textContent=String(skipStep);
 el('jumpStep').textContent='±'+skipStep+'s';
 el('back').setAttribute('aria-label','Retroceder '+skipStep+' segundos');
 el('forward').setAttribute('aria-label','Avanzar '+skipStep+' segundos');
 el('back').title='Retroceder '+skipStep+' segundos';el('forward').title='Avanzar '+skipStep+' segundos';
 setTextIfChanged(el('cinemaCenterBack'),String(skipStep));setTextIfChanged(el('cinemaCenterForward'),String(skipStep));
 el('cinemaCenterBack').setAttribute('aria-label','Retroceder '+skipStep+' segundos');el('cinemaCenterForward').setAttribute('aria-label','Avanzar '+skipStep+' segundos');
 if(focusActive)cinemaScheduleHide();
};
el('sync').onclick=()=>poll(true);
el('sound').onclick=()=>{
 if(!mediaReady)return;
 muted=!muted;
 if(isYouTube){try{if(muted)yt.mute();else yt.unMute()}catch(e){}}
 else video.muted=muted;
 el('sound').textContent=muted?'♫ Silenciado':'♫ Sonido';
 el('sound').setAttribute('aria-pressed',muted?'true':'false');
 el('sound').setAttribute('aria-label',muted?'Activar sonido':'Silenciar sonido');
};
function seekGestureCurrent(gesture,current){
 return !!gesture&&!!current&&['page','decoder','source','epoch','generation'].every(key=>Object.is(gesture[key],current[key]));
}
function seekContext(){
 return {page:pageEpoch,decoder:sourceGeneration,source:activeSourceId,epoch:activeSourceEpoch,generation:lastState?.stateGeneration};
}
function beginSeekGesture(){
 if(!pageActive||!roomControlsAllowed()||seek.disabled||!mediaReady||liveNow())return;
 seekGesture=seekContext();dragging=true;cinemaClearTimer();
}
function finishSeekGesture(commit){
 const gesture=seekGesture;const value=Number(seek.value);
 seekGesture=null;dragging=false;el('cinemaTimePreview').hidden=true;
 if(commit){
  if(!pageActive||!roomControlsAllowed()||!seekGestureCurrent(gesture,seekContext())||liveNow()||!mediaReady||!Number.isFinite(value)){
   poll(true);updateProgress();
  }else command('seek',value);
 }else updateProgress();
 cinemaScheduleHide();
}
seek.onpointerdown=beginSeekGesture;
seek.oninput=()=>{
 if(!seekGesture)beginSeekGesture();
 if(!seekGestureCurrent(seekGesture,seekContext())){dragging=false;updateProgress();return;}
 dragging=true;cinemaClearTimer();
 el('elapsed').textContent=stamp(Number(seek.value));paintCinemaProgress(Number(seek.value),durationNow());
 const d=durationNow(),pos=Number(seek.value),hint=el('cinemaTimePreview');
 if(Number.isFinite(d)&&d>0){hint.hidden=false;setTextIfChanged(hint,stamp(pos));hint.style.setProperty('--preview-position',(Math.max(0,Math.min(1,pos/d))*100)+'%')}
};
seek.onpointercancel=()=>finishSeekGesture(false);
seek.onpointerup=()=>{
 // Some browsers do not emit change when the thumb has not moved.
 const gesture=seekGesture;
 setTimeout(()=>{if(gesture&&seekGesture===gesture)finishSeekGesture(false)},0);
};
seek.onchange=()=>finishSeekGesture(true);

