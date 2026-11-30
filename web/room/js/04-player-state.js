function localState(){
 if(currentScreen==='companion')return 'ready';
 if(mediaError)return 'error';
 if(localEnded)return 'ready';
 if(localBlocked)return 'blocked';
 if(!mediaReady)return 'loading';
 if(joined&&!pausedNow())return 'playing';
 return localVerified?'ready':'loading';
}
// @room-policy activationPresentation (generated; edit web/room/presentation-policy.cjs)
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
// @room-policy stamp (generated; edit web/room/presentation-policy.cjs)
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
 seekController?.invalidateStale();
 const position=seekController?.isDragging()?Number(seek.value):localEnded&&finite?d:timeNow();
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
 el('cinemaTimePreview').hidden=!seekController?.isDragging()||!canSeek;
 if(seekController?.isDragging()&&canSeek){const hint=el('cinemaTimePreview');setTextIfChanged(hint,stamp(position));hint.style.setProperty('--preview-position',(Math.max(0,Math.min(1,position/d))*100)+'%');}
 const disabled=!canSeek||!roomControlsAllowed();
 if(seek.disabled!==disabled)seek.disabled=disabled;
 if(canSeek){
  const max=String(d);
  if(seek.max!==max)seek.max=max;
  if(!seekController?.isDragging()){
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
