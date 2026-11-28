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

