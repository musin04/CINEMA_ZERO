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
    !seekController?.isDragging()&&Date.now()-localSeekingAt>800&&!liveNow()){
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
   setAccessGate(true);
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
