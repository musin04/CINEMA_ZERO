// @room-policy diagnosticAdvice (generated; edit web/room/presentation-policy.cjs)
function diagnosticAdvice(cause){
 if(!cause)return 'Sin incidentes recientes prioritarios';
 const actions={
  accept_failed:'Servidor de sala: intentando recuperar el puerto.',
  retry_exhausted:'Servidor de sala: recuperación agotada; reinicia la sala.',
  worker_limit:'Servidor HTTP saturado; espera los reintentos.',
  signaling_limit:'LIVE saturado; espera antes de reconectar.',
  stream_limit:'Demasiadas transferencias multimedia simultáneas.',
  commit_failed:'No se confirmó el cambio; comprueba el almacenamiento.',
  rollback_failed:'No se pudo restaurar el estado; reinicia la sala.'
 };
 if(cause.reason==='operation_failed')return cause.component==='live'?
  'LIVE: operación fallida; se permite recuperación controlada.':'HTTP: operación fallida; comprueba la conexión.';
 return actions[cause.reason]||'Incidente sin diagnóstico concluyente.';
}
// @room-policy createRoomDiagnosticsController (generated; edit web/room/diagnostics-controller.cjs)
function createRoomDiagnosticsController({document,el,video,readContext,roomJson,token,setTextIfChanged,diagnosticAdvice,browserCapabilities,pausedNow,now=Date.now,perfNow=now,memoryBytes=()=>undefined}){
 let diagOpen=false,frameSample=null,lastDiagnosticsPaint=-Infinity,serverDiagAt=-Infinity,serverDiagBusy=false,serverDiagnosis=null,serverIdentity=null;
 async function refreshServerDiagnosis(){
  const context=readContext();
  if(!diagOpen||!context.roomAuthorized||!context.isHost||document.hidden||!context.pageActive||serverDiagBusy)return;
  const epoch=context.pageEpoch,ownerKey=context.ownerKey;
  const current=()=>{const c=readContext();return diagOpen&&c.pageActive&&c.roomAuthorized&&c.isHost&&c.pageEpoch===epoch&&c.ownerKey===ownerKey;};
  if(serverIdentity?.epoch!==epoch||serverIdentity?.ownerKey!==ownerKey){
   serverDiagnosis=null;serverDiagAt=-Infinity;serverIdentity={epoch,ownerKey};
  }
  if(now()-serverDiagAt<5000)return;
  serverDiagAt=now();serverDiagBusy=true;
  try{
   const response=await roomJson('/api/diagnostics/'+token,{cache:'no-store',headers:{'X-Cinema-Owner':ownerKey}});
   if(current())serverDiagnosis=response.ok?response.data:null;
  }catch(e){if(current())serverDiagnosis=null;}
  finally{serverDiagBusy=false;}
 }
 function refreshDiagnostics(){
  if(!diagOpen||document.hidden)return;
  const nowMs=now();if(nowMs-lastDiagnosticsPaint<1000)return;
  lastDiagnosticsPaint=nowMs;
  const {isYouTube,format,hls,realtimeOnline,measuredHalfRttMs,mediaPolicy,latencyPolicy,livePc,liveVideo,
   liveRtcStats,activeSourceId,lastRevision,mediaError,localEnded,localBlocked,mediaReady,isHost,roomAuthorized,pageActive,pageEpoch,ownerKey}=readContext();
  if(!roomAuthorized||!isHost||!pageActive||serverIdentity?.epoch!==pageEpoch||serverIdentity?.ownerKey!==ownerKey)serverDiagnosis=null;
  refreshServerDiagnosis();
  const rows=[],fmt=n=>Number.isFinite(n)?String(Math.round(n)):'—';
  const resolution=isYouTube?'—':video.videoWidth&&video.videoHeight?video.videoWidth+' × '+video.videoHeight:'—';
  rows.push(['Fuente',isYouTube?'YouTube':format.toUpperCase()],['Resolución decodificada',resolution]);
  let fps='—',drops='—',buffer='—',bitrate='—';
  if(!isYouTube&&typeof video.getVideoPlaybackQuality==='function'){
   try{
    const q=video.getVideoPlaybackQuality(),now=perfNow();
    drops=fmt(q.droppedVideoFrames);
    if(frameSample&&now-frameSample.t>200&&q.totalVideoFrames>=frameSample.frames)fps=fmt((q.totalVideoFrames-frameSample.frames)*1000/(now-frameSample.t));
    frameSample={t:now,frames:q.totalVideoFrames};
   }catch(e){}
  }
  if(!isYouTube&&video.buffered){
   try{for(let i=0;i<video.buffered.length;i++){
    if(video.buffered.start(i)<=video.currentTime&&video.buffered.end(i)>=video.currentTime){
     buffer=(video.buffered.end(i)-video.currentTime).toFixed(1)+' s';break;
    }
   }}catch(e){}
  }
  if(format==='hls'&&hls&&Array.isArray(hls.levels)){
   const level=hls.levels[hls.currentLevel<0?hls.loadLevel:hls.currentLevel];
   if(level&&Number.isFinite(level.bitrate))bitrate=fmt(level.bitrate/1000)+' kb/s (nivel)';
  }
  rows.push(['FPS aproximados',fps],['Frames perdidos',drops],['Búfer disponible',buffer],
  ['Bitrate HLS anunciado',bitrate],
  ['Códec decodificado',isYouTube?'Gestionado por YouTube':'No expuesto por este navegador'],
  ['Memoria JS',Number.isFinite(memoryBytes())?
    fmt(memoryBytes()/1048576)+' MiB (solo JS)':'—'],
  ['Capacidades declaradas',browserCapabilities()],['Transporte',realtimeOnline?'WebSocket':'HTTP respaldo'],
  ['RTT estimado',measuredHalfRttMs?fmt(measuredHalfRttMs*2)+' ms':'—'],
  ['Adaptación local',mediaPolicy.pressure?'Protección de reproducción':latencyPolicy.pressure?'Red inestable':'Normal'],
  ['Jitter estimado',latencyPolicy.mean===null?'—':fmt(latencyPolicy.jitter)+' ms'],
  ['LIVE WebRTC',livePc?(livePc.connectionState||'conectando'):'Inactivo'],
  ['LIVE resolución',livePc&&liveVideo.videoWidth&&liveVideo.videoHeight?
   liveVideo.videoWidth+' × '+liveVideo.videoHeight:'—'],
  ['Estadísticas LIVE',liveRtcStats],
  ['Fuente / revisión',String(activeSourceId??'—')+' / '+String(lastRevision>=0?lastRevision:'—')],
  ['Estado',mediaError?'Error: '+mediaError:localEnded?'Finalizado':localBlocked?'Reproducción bloqueada':!mediaReady?'Cargando':pausedNow()?'Pausado':'Reproduciendo']);
  let advice='No se han detectado problemas en las métricas disponibles. Esto no equivale a una prueba de todos los códecs.';
  if(mediaError)advice='Error de fuente: '+mediaError;
  else if(format==='mkv'||format==='ts')advice='Este contenedor requiere Media3 y códecs compatibles: abre CINEMA ZERO en Android/TV o convierte fuera de la app.';
  else if(localBlocked)advice='El navegador bloquea la reproducción automática con audio: pulsa Activar este dispositivo.';
  else if(!mediaReady)advice='Reproductor cargando: revisa fuente y soporte del dispositivo si persiste.';
  else if(livePc&&['failed','disconnected'].includes(livePc.connectionState))
   advice='LIVE SHARE perdió su enlace WebRTC. Comprueba la Wi-Fi y vuelve a entrar.';
  else if(measuredHalfRttMs>500)advice='Latencia elevada de la sala local: revisa señal Wi-Fi y aislamiento de clientes.';
  else if(!realtimeOnline)advice='WebSocket no activo. La sala utiliza HTTP de respaldo; revisa la red si se perciben retrasos.';
  if(isHost){
   rows.push(['Incidente del servidor',serverDiagnosis?diagnosticAdvice(serverDiagnosis.cause):'Sin datos disponibles']);
   if(serverDiagnosis?.counts)rows.push(['Eventos registrados',fmt(Object.values(serverDiagnosis.counts).reduce((sum,n)=>sum+(Number.isFinite(n)?n:0),0))]);
  }
  setTextIfChanged(el('diagIssues'),advice);
  const grid=el('diagGrid');
  if(grid.children.length!==rows.length){
   grid.replaceChildren(...rows.map(()=>{
    const cell=document.createElement('div');cell.className='diag-cell';return cell;
   }));
  }
  rows.forEach(([key,value],i)=>setTextIfChanged(grid.children[i],key+': '+value));
 }
 function toggleDiagnostics(on){
  diagOpen=!!on;el('diagPanel').hidden=!diagOpen;
  el('diagToggle').setAttribute('aria-expanded',diagOpen?'true':'false');
  frameSample=null;lastDiagnosticsPaint=-Infinity;refreshDiagnostics();
 }
 function bind(){
  el('diagToggle').onclick=()=>toggleDiagnostics(!diagOpen);
  el('diagClose').onclick=()=>toggleDiagnostics(false);
 }
 return {refreshDiagnostics,toggleDiagnostics,bind,isOpen:()=>diagOpen};
}
const roomDiagnostics=createRoomDiagnosticsController({document,el,video,roomJson,token,setTextIfChanged,diagnosticAdvice,browserCapabilities,pausedNow,
 readContext:()=>({roomAuthorized,isHost,pageActive,pageEpoch,ownerKey,isYouTube,format,hls,realtimeOnline,measuredHalfRttMs,mediaPolicy,latencyPolicy,livePc,liveVideo,liveRtcStats,activeSourceId,lastRevision,mediaError,localEnded,localBlocked,mediaReady}),
 perfNow:()=>performance.now(),memoryBytes:()=>window.performance?.memory?.usedJSHeapSize});
function refreshDiagnostics(){return roomDiagnostics.refreshDiagnostics();}
function toggleDiagnostics(on){return roomDiagnostics.toggleDiagnostics(on);}
roomDiagnostics.bind();
const liveVideo=el('liveVideo');
