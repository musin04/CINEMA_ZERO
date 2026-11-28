// Pure local controller. Unknown telemetry is not evidence of overload.
// Two stressed samples lower the cap; six healthy samples restore one level.
// @room-policy adaptiveMediaStep (generated; edit web/room/adaptive-policy.cjs)
function adaptiveMediaStep(previous,sample){
 const n={...previous};
 const buffer=Number.isFinite(sample.buffer)&&sample.buffer>=0?sample.buffer:null;
 const drops=Number.isFinite(sample.drops)&&sample.drops>=0&&sample.drops<=1?sample.drops:null;
 const elapsed=Number.isFinite(sample.elapsed)&&sample.elapsed>=1&&sample.elapsed<=5?sample.elapsed:null;
 const slope=buffer!==null&&Number.isFinite(previous.buffer)&&elapsed!==null?
  (buffer-previous.buffer)/elapsed:null;
 n.buffer=buffer;
 const projected=slope!==null&&slope<0?buffer+slope*4:buffer;
 const risk=(buffer!==null&&buffer<2)||(projected!==null&&projected<2&&slope!==null&&slope<-.25)||
  (drops!==null&&drops>.10);
 const healthy=buffer!==null&&buffer>=8&&!(slope!==null&&slope<-.25)&&(drops===null||drops<.025);
 n.bad=risk?Math.min(2,n.bad+1):0;
 n.good=healthy?Math.min(6,n.good+1):0;
 if(n.bad>=2){
  n.pressure=true;n.good=0;n.bad=0;
  if(Number.isInteger(sample.level)&&sample.level>=0&&sample.level<sample.levels&&sample.levels>1){
   const base=n.cap<0?sample.level:Math.min(n.cap,sample.level);
   n.cap=Math.max(0,base-1);
  }
 }else if(n.good>=6){
  n.pressure=false;n.bad=0;n.good=0;
  if(n.cap>=0)n.cap=n.cap+1>=sample.levels-1?-1:n.cap+1;
 }
 return n;
}
// @room-policy adaptivePollDelay (generated; edit web/room/adaptive-policy.cjs)
function adaptivePollDelay(failures){
 return Math.min(4800,1200*2**Math.min(2,Math.max(0,failures)));
}
let mediaPolicy={buffer:null,bad:0,good:0,cap:-1,pressure:false};
let policyFrame=null,policyAt=0,httpFailures=0;
// @room-policy adaptiveLatencyStep (generated; edit web/room/adaptive-policy.cjs)
function adaptiveLatencyStep(previous,rtt){
 if(!Number.isFinite(rtt)||rtt<0||rtt>30000)return previous;
 const mean=previous.mean===null?rtt:previous.mean*.8+rtt*.2;
 const jitter=previous.mean===null?0:previous.jitter*.75+Math.abs(rtt-previous.mean)*.25;
 const stressed=mean+jitter*2>650;
 const calm=mean+jitter*2<250;
 const bad=stressed?Math.min(3,previous.bad+1):0;
 const good=calm?Math.min(5,previous.good+1):0;
 return {mean,jitter,bad,good,pressure:bad>=3||(previous.pressure&&good<5)};
}
let latencyPolicy={mean:null,jitter:0,bad:0,good:0,pressure:false};
function resetMediaPolicy(){
 mediaPolicy={buffer:null,bad:0,good:0,cap:-1,pressure:false};
 policyFrame=null;policyAt=0;
 if(hls)try{hls.autoLevelCapping=-1}catch(e){}
}
function sampleAdaptiveMedia(){
 if(document.hidden||!pageActive||currentScreen!=='player'||isYouTube||!mediaReady||
    mediaError||localEnded||!lastState?.playing||video.paused||video.seeking){
  policyFrame=null;policyAt=0;mediaPolicy.buffer=null;mediaPolicy.bad=0;mediaPolicy.good=0;return;
 }
 const now=performance.now(),elapsed=policyAt?(now-policyAt)/1000:0;
 if(policyAt&&elapsed<2)return;
 policyAt=now;
 let buffer=null,drops=null;
 try{
  const time=video.currentTime;
  for(let i=0;i<video.buffered.length;i++){
   if(video.buffered.start(i)<=time&&video.buffered.end(i)>=time){buffer=video.buffered.end(i)-time;break;}
  }
  if(buffer===null&&video.readyState<3)buffer=0;
 }catch(e){}
 try{
  if(typeof video.getVideoPlaybackQuality==='function'){
   const q=video.getVideoPlaybackQuality();
   if(policyFrame&&elapsed>=1&&elapsed<=5){
    const total=q.totalVideoFrames-policyFrame.total,drop=q.droppedVideoFrames-policyFrame.dropped;
    if(total>=12&&drop>=0&&drop<=total)drops=drop/total;
   }
   policyFrame={total:q.totalVideoFrames,dropped:q.droppedVideoFrames};
  }
 }catch(e){policyFrame=null;}
 const auto=hls&&Array.isArray(hls.levels)&&String(quality.value)==='-1'&&hls.autoLevelEnabled!==false;
 const level=auto?(hls.currentLevel>=0?hls.currentLevel:hls.loadLevel):-1;
 const levels=auto?hls.levels.length:0;
 const next=adaptiveMediaStep(mediaPolicy,{buffer,drops,elapsed,level,levels});
 if(!auto)next.cap=-1;
 if(auto&&next.cap!==mediaPolicy.cap){
  try{hls.autoLevelCapping=next.cap}catch(e){next.cap=mediaPolicy.cap;}
 }
 mediaPolicy=next;
}
let diagOpen=false,frameSample=null;
let socialRevisionSeen=-1,socialEventSeen=0,unreadSocial=0,socialSending=false,socialPulseTimer=null;
let chatFingerprint=null,chatLastId=0,chatPending=0;
let livePc=null,livePeerId='',liveAnswerSet=false,liveOfferAccepted=false;
let liveAudioCtx=null,liveAudioNextAt=0;
let livePendingLocal=[],livePendingRemote=[],livePolling=false,livePollTimer=null;
let liveGeneration=0,liveLeavePending=Promise.resolve(),liveReconnectTimer=null;
let liveStatusBusy=false,liveSessionId='';
let lastLiveProbe=0,liveInfo=null,liveRtcStats='—';
let liveWasActive=false,liveAutoOpened=false,liveAutoAttempts=0,liveAutoRetryAt=0,liveJoining=false;
// Back off rather than permanently abandon LIVE after three failed attempts.
function scheduleLiveRetry(message,minimumMs=0){
 if(liveOptedOut)return;
 liveAutoRetryAt=Date.now()+Math.max(minimumMs,
  Math.min(20000,Math.round(900*Math.pow(1.7,Math.min(7,liveAutoAttempts)))));
 if(message)liveState(message);
}
let liveOptedOut=saved('cz_live_optout_'+token)==='1',liveJoinStartedAt=0,liveReceivedFirstFrame=false,liveMissingFrameWarned=false;
let liveLastFrameAt=0,liveLastFrameTimeout=16000;
let rtcSample=null,rtcSampleAt=0,rtcStatsBusy=false;

function roomControlsAllowed(){
 return roomAuthorized&&(isHost||lastState?.guestControls===true);
}

/** The server broadcasts social updates inside the authenticated room snapshot. */
// Pure health classifier. Unknown measurements are never treated as proof of health.
// @room-policy compassStatus (generated; edit web/room/compass-policy.cjs)
function compassStatus(s){
 if(!s.authorized)return {state:'access',title:'Acceso pendiente',advice:'Entra con el PIN privado de la sala.'};
 if(!s.fresh)return {state:'connection',title:'Recuperando conexión',advice:'Comprueba que ambos dispositivos pueden comunicarse por la misma red. No hace falta cerrar la sala.'};
 if(s.error)return {state:'source',title:'Fuente no disponible',advice:'Comprueba el archivo o enlace y la compatibilidad del dispositivo.'};
 if(s.companion)return {state:'companion',title:'Segunda pantalla',advice:'Chat y cola disponibles sin reproducir otra copia del vídeo.'};
 if(s.blocked)return {state:'activate',title:'Activación necesaria',advice:'Toca Activar para permitir la reproducción en este dispositivo.'};
 if(!s.ready)return {state:'loading',title:'Preparando vídeo',advice:'Esperando al reproductor. Si no avanza, comprueba la fuente.'};
 if(s.stalled)return {state:'stall',title:'Imagen sin avance',advice:'Se está comprobando la sincronización local. No se pausa ni cambia el vídeo del grupo.'};
 if(s.pressure)return {state:'adaptive',title:'Calidad adaptativa',advice:'Se ha detectado presión de red o del decodificador. Cinema Pro ajusta la calidad cuando la fuente lo permite.'};
 return {state:'ready',title:'Sala conectada',advice:s.playing?'Reproducción solicitada; la conexión está confirmada.':'Sala preparada o en pausa.'};
}
// Monotonic, source-scoped stall observation. Background tabs, pause, seek and
// missing samples cannot generate an automatic recovery. One attempt per 30 s.
// @room-policy compassStall (generated; edit web/room/compass-policy.cjs)
function compassStall(previous,s){
 const valid=s.active&&Number.isFinite(s.now)&&Number.isFinite(s.position)&&s.position>=0;
 if(!valid)return {source:null,position:null,since:null,lastAttempt:previous.lastAttempt,stalled:false,recover:false};
 if(previous.source!==s.source||!Number.isFinite(previous.position)||s.now<previous.since||Math.abs(s.position-previous.position)>.12)
  return {source:s.source,position:s.position,since:s.now,lastAttempt:previous.lastAttempt,stalled:false,recover:false};
 const stalled=s.now-previous.since>=8000;
 const recover=stalled&&(!Number.isFinite(previous.lastAttempt)||s.now-previous.lastAttempt>=30000);
 return {...previous,stalled,recover,lastAttempt:recover?s.now:previous.lastAttempt};
}
let compassObservation={source:null,position:null,since:null,lastAttempt:null,stalled:false,recover:false};
let compassSampleAt=-Infinity,compassConfirmedAt=null,compassActionAt=-Infinity;
let compassReloadedSource=null,compassCheckedSource=null;
// A recovery plan is local, finite and only valid for a fresh authoritative source.
// @room-policy compassRecoveryPlan (generated; edit web/room/compass-policy.cjs)
function compassRecoveryPlan(s){
 if(!s.fresh||!s.active||!s.stalled||!s.recover||!s.source)return 'none';
 if(s.checked!==s.source)return 'check';
 if(s.reloaded===s.source||!['mp4','webm'].includes(s.format))return 'check';
 return 'reload';
}
// @room-policy compassFresh (generated; edit web/room/compass-policy.cjs)
function compassFresh(at,now){
 return Number.isFinite(at)&&Number.isFinite(now)&&now>=at&&now-at<=12000;
}
function refreshCompass(){
 if(!el('compassState')||document.hidden||!pageActive)return;
 const now=performance.now();if(now-compassSampleAt<1000)return;
 compassSampleAt=now;
 const active=currentScreen==='player'&&roomAuthorized&&joined&&mediaReady&&!!lastState?.playing&&!lastState.ended&&!mediaError&&!localBlocked&&!localEnded&&!isYouTube&&!video.paused&&!video.seeking&&!dragging&&!liveNow();
 compassObservation=compassStall(compassObservation,{active,now,position:video.currentTime,source:String(activeSourceEpoch)+'/'+String(activeSourceId)});
 const fresh=compassFresh(compassConfirmedAt,now);
 const key=compassObservation.source;
 const plan=compassRecoveryPlan({fresh,active,stalled:compassObservation.stalled,recover:compassObservation.recover,source:key,checked:compassCheckedSource,reloaded:compassReloadedSource,format});
 if(plan==='check'){
  compassCheckedSource=key;poll(true);
 }else if(plan==='reload'&&lastState?.source?.id===activeSourceId&&lastState.sourceEpoch===activeSourceEpoch){
  // One reload per source epoch. Never send a shared control or seek live media.
  compassReloadedSource=key;
  switchSource(lastState.source,true);
  compassObservation=compassStall(compassObservation,{active:false});
  poll(true);
 }
 const report=compassStatus({authorized:roomAuthorized,fresh,error:!!mediaError,companion:currentScreen==='companion',blocked:localBlocked,ready:mediaReady,stalled:compassObservation.stalled,pressure:mediaPolicy.pressure||latencyPolicy.pressure,playing:!!lastState?.playing});
 refreshImperialHealth(report,fresh);
 el('cinemaCompass').setAttribute('data-health',report.state==='ready'?'ready':report.state==='connection'?'unknown':'attention');
 setTextIfChanged(el('compassState'),report.title);
 setTextIfChanged(el('compassAdvice'),report.advice);
 setTextIfChanged(el('compassTransport'),(realtimeOnline?'WebSocket activo':'HTTP local de respaldo')+' · '+(format==='youtube'?'YouTube necesita Internet':format==='hls'||format==='dash'?'La fuente puede necesitar Internet':'Un archivo local no requiere Internet exterior')+' · sin telemetría externa');
 el('compassCompanion').hidden=!roomAuthorized||!isHost||!/^\d{6}$/.test(joinPin||'');
 setTextIfChanged(el('compassRepair'),report.state==='activate'?'Activar este dispositivo':report.state==='source'?'Reintentar vídeo':'Comprobar conexión');
}
function refreshImperialHealth(report,fresh){
 const healthy=report.state==='ready',attention=['adaptive','stall','source','activate'].includes(report.state);
 const ring=el('imperialRing');if(!ring)return;
 ring.setAttribute('data-health',healthy?'ready':attention?'attention':'unknown');
 setTextIfChanged(el('imperialHealth'),healthy?'✓':attention?'!':'—');
 setTextIfChanged(el('imperialHealthLabel'),report.title);
 setTextIfChanged(el('imperialQuality'),'Calidad: '+(!isYouTube&&video.videoHeight>0?video.videoHeight+'p':isYouTube?'según YouTube':'sin medir'));
 setTextIfChanged(el('imperialSync'),'Sincronización: '+(fresh&&cinemaDriftMs!==null&&Date.now()-cinemaDriftAt<5000?Math.round(cinemaDriftMs)+' ms estimados':'sin medir'));
 setTextIfChanged(el('imperialConnection'),'Conexión: '+(fresh?'confirmada':'sin confirmar'));
 setTextIfChanged(el('imperialAdaptive'),'Adaptación: '+(!fresh?'sin medir':report.state==='adaptive'?'ajustando calidad':'sin alerta de presión'));
}
// @room-policy canRetryLocalSource (generated; edit web/room/compass-policy.cjs)
function canRetryLocalSource(s){
 return !!(s.authorized&&s.active&&s.player&&s.error&&!s.ended&&s.fresh&&Number.isSafeInteger(s.id)&&s.id===s.source?.id&&Number.isSafeInteger(s.epoch)&&s.epoch===s.sourceEpoch&&['mp4','webm','hls','dash','youtube'].includes(s.format));
}
function retryLocalPlayback(){
 if(!roomAuthorized||!pageActive||currentScreen!=='player'||localEnded||lastState?.ended)return;
 const now=performance.now();if(now-compassActionAt<3000)return;compassActionAt=now;
 if(canRetryLocalSource({authorized:roomAuthorized,active:pageActive,player:true,error:!!mediaError,ended:localEnded||!!lastState?.ended,fresh:compassFresh(compassConfirmedAt,now),id:activeSourceId,epoch:activeSourceEpoch,source:lastState?.source,sourceEpoch:lastState?.sourceEpoch,format})){
  // Explicit retry rebuilds only this receiver, never the room's playhead.
  switchSource(lastState.source,true);activationPanel();
 }
 openRealtime();poll(true);refreshLiveStatus();sendPresence(true);
}
if(el('compassRepair'))el('compassRepair').onclick=()=>{
 if(!roomAuthorized||!pageActive)return;
 if(mediaError&&currentScreen==='player'){retryLocalPlayback();return;}
 if(localBlocked){activateHere();return;}
 const now=performance.now();if(now-compassActionAt<3000)return;compassActionAt=now;
 openRealtime();poll(true);refreshLiveStatus();sendPresence(true);
};
