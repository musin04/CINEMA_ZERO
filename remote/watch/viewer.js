'use strict';
const room = location.pathname.split('/').pop();
const base = '/api/rooms/' + room;
const element = id => document.getElementById(id);
const info = element('status'),video=element('video'),stage=element('stage');
let rotation=0;
let viewerToken='',peer=null,peerId='',timer=null,audioCtx=null,audioAt=0;
let remoteReady=false,pending=[],seenAnswer=false,closed=false;
let iceQueue=[],iceSending=false,pollBusy=false;
let connecting=false,recovering=false,connectionEpoch=0,lastRecoveryAt=0,recoveryTimer=null;
let peerCreatedAt=0,suppressAutoResume=false;

let ipRemotePaused=false,ipRemoteLevel=1,ipRemoteMuted=true,ipRemoteGain=null,ipRemoteContext=null;
const ipRemoteN=name=>element('ipRemote'+name);
function ipRemoteRefresh(){
 const vid=video;
 if(!ipRemoteN('Top'))return;
 vid.controls=false;
 ipRemoteN('Exit').setAttribute('aria-label',remoteIsImmersive()?'Salir de pantalla completa':'Pantalla completa');
 ipRemoteN('Exit').setAttribute('title',remoteIsImmersive()?'Salir de pantalla completa':'Pantalla completa');
 const ready=!!vid.srcObject&&!ipRemotePaused&&!!peer&&peer.connectionState==='connected';
 ipRemoteN('OnAir').textContent=ipRemotePaused?'PAUSA LOCAL':ready?'EN DIRECTO':'CONECTANDO';
 ipRemoteN('OnAir').setAttribute('data-live',String(ready));ipRemoteN('Signal').setAttribute('data-live',String(ready));
 const pause=ipRemoteN('Pause'),mute=ipRemoteN('Mute'),paused=ipRemotePaused,muted=vid.muted||ipRemoteLevel===0;
 if(pause.getAttribute?.('data-state')!==String(paused)){pause.setAttribute('data-state',String(paused));pause.setAttribute('aria-label',paused?'Volver al directo':'Pausar imagen local');pause.innerHTML=paused?"<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.65\" stroke-linecap=\"round\" stroke-linejoin=\"round\" aria-hidden=\"true\"><path fill=\"currentColor\" stroke=\"none\" d=\"m7 4 13 8-13 8Z\"/></svg>":"<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.65\" stroke-linecap=\"round\" stroke-linejoin=\"round\" aria-hidden=\"true\"><path stroke-width=\"3\" d=\"M9 5v14m6-14v14\"/></svg>";}
 if(mute.getAttribute?.('data-state')!==String(muted)){mute.setAttribute('data-state',String(muted));mute.setAttribute('aria-label',muted?'Activar sonido':'Silenciar');mute.innerHTML=muted?"<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.65\" stroke-linecap=\"round\" stroke-linejoin=\"round\" aria-hidden=\"true\"><path d=\"M3 9h4l5-4v14l-5-4H3Z M16 9l5 6m0-6-5 6\"/></svg>":"<svg viewBox=\"0 0 24 24\" fill=\"none\" stroke=\"currentColor\" stroke-width=\"1.65\" stroke-linecap=\"round\" stroke-linejoin=\"round\" aria-hidden=\"true\"><path d=\"M3 9h4l5-4v14l-5-4H3Z M15 8a6 6 0 0 1 0 8m3-11a10 10 0 0 1 0 14\"/></svg>";}
 ipRemoteN('Quality').textContent=vid.videoWidth&&vid.videoHeight?vid.videoWidth+' × '+vid.videoHeight:'—';
 const tracks=Array.from(vid.textTracks||[]),select=ipRemoteN('Captions'),key=tracks.map(t=>t.label||t.language||'Pista').join('|');
 if(select.dataset&&select.dataset.tracks!==key){select.dataset.tracks=key;select.replaceChildren();for(const [i,name] of [[-1,tracks.length?'Desactivados':'No disponibles'],...tracks.map((t,i)=>[i,t.label||t.language||'Pista '+(i+1)])]){const option=document.createElement('option');option.value=String(i);option.textContent=name;select.appendChild(option);}}
 select.disabled=!tracks.length;
 if(tracks.length)select.value=String(tracks.findIndex(track=>track.mode==='showing'));
}
// Native media controls and the immersive controls share the same receiver state.
function ipRemoteSyncMedia(kind){
 const vid=video;
 if(!vid.srcObject)return;
 if(kind==='volumechange'){
  ipRemoteLevel=vid.volume;ipRemoteMuted=vid.muted;
  ipRemoteN('Volume').value=String(Math.round(vid.volume*100));
  ipRemoteN('VolumeValue').textContent=Math.round(vid.volume*100)+'%';
 }else if(!remoteIsImmersive()){
  ipRemotePaused=vid.paused;
 }
 ipRemoteAudio(audioCtx);ipRemoteRefresh();
}
function ipRemoteAudio(ctx){
 if(!ctx||typeof ctx.createGain!=='function')return ctx?.destination;
 if(ipRemoteContext!==ctx){ipRemoteContext=ctx;ipRemoteGain=ctx.createGain();ipRemoteGain.connect(ctx.destination);}
 ipRemoteGain.gain.value=ipRemoteMuted||ipRemotePaused?0:ipRemoteLevel;return ipRemoteGain;
}
function ipRemoteClose(){
 const panel=ipRemoteN('Menu'),root=stage;if(!panel)return;
 panel.hidden=true;root.classList.remove('ip-options-open');ipRemoteN('Settings').setAttribute('aria-expanded','false');
}
async function ipRemoteOpen(){
 if(!remoteIsImmersive())await enterFullscreen();
 if(!remoteIsImmersive())return;
 const root=stage;root.classList.remove('ip-clean');ipRemoteN('Cinema').checked=false;ipRemoteN('Menu').hidden=false;root.classList.add('ip-options-open');ipRemoteN('Settings').setAttribute('aria-expanded','true');
 ipRemoteRefresh();updateVideoLayout();ipRemoteN('Close').focus?.({preventScroll:true});
}
// Escape dismisses only the top LIVE layer; never tears down the room.
function ipRemoteEscape(event){
 if(event.key!=='Escape'||!remoteIsImmersive())return false;
 const root=stage;
 if(root.classList.contains('ip-options-open')){ipRemoteClose();updateVideoLayout();}
 else if(root.classList.contains('chat-immersive')){showRemoteChat(false);}
 else if(root.classList.contains('ip-clean')){root.classList.remove('ip-clean');ipRemoteN('Cinema').checked=false;}
 else return false;
 event.preventDefault?.();event.stopPropagation?.();
 ipRemoteN('Settings').focus?.({preventScroll:true});return true;
}
function ipRemoteBind(){
 if(!ipRemoteN('Top'))return;
 const root=stage,vid=video;
 for(const event of ['volumechange','play','pause'])vid.addEventListener?.(event,()=>ipRemoteSyncMedia(event));
 const on=(name,fn)=>{const n=ipRemoteN(name);if(n)n.onclick=fn;};
 root.addEventListener?.('keydown',ipRemoteEscape);
 element('remotePicture').setAttribute?.('tabindex','-1');
 const resize=()=>{updateVideoLayout();ipRemoteRefresh();};
 const close=()=>{ipRemoteClose();resize();ipRemoteN('Settings').focus?.({preventScroll:true});};
 on('Settings',()=>root.classList.contains('ip-options-open')?close():ipRemoteOpen());on('Close',close);
 on('Pause',async()=>{if(!vid.srcObject)return;if(ipRemotePaused){ipRemotePaused=false;try{await vid.play();}catch{ipRemotePaused=true;}}else{ipRemotePaused=true;vid.pause();}ipRemoteAudio(audioCtx);ipRemoteRefresh();});
 on('Mute',async()=>{if(vid.muted||ipRemoteLevel===0){if(ipRemoteLevel===0){ipRemoteLevel=1;vid.volume=1;ipRemoteN('Volume').value='100';ipRemoteN('VolumeValue').textContent='100%';}ipRemoteMuted=false;vid.muted=false;const Ctor=window.AudioContext||window.webkitAudioContext;if(!audioCtx&&Ctor)try{audioCtx=new Ctor({sampleRate:48000});}catch{}if(audioCtx&&audioCtx.state!=='running')await audioCtx.resume().catch(()=>{});if(!ipRemotePaused)try{await vid.play();}catch{}}else{ipRemoteMuted=true;vid.muted=true;}ipRemoteAudio(audioCtx);ipRemoteRefresh();});
 on('Exit',()=>remoteIsImmersive()?exitFullscreen():enterFullscreen());on('MenuFull',exitFullscreen);
 const chat=()=>{close();if(!root.classList.contains('chat-immersive'))showRemoteChat(true);};on('MenuChat',chat);on('React',chat);
 on('Advanced',()=>{const extra=ipRemoteN('Extra');extra.hidden=!extra.hidden;});
 on('Details',()=>{ipRemoteN('Extra').hidden=false;ipRemoteN('Note').textContent=element('streamInfo').textContent+' · '+info.textContent;});
 on('Share',async()=>{const note=ipRemoteN('Note');const pin=tabPin();if(!viewerToken||!/^\d{6}$/.test(pin)){note.textContent='Invitación no disponible.';return;}const url=location.origin+location.pathname+'#pin='+pin;try{if(navigator.share){await navigator.share({title:'CINEMA PRO · Directo privado',url});return;}if(navigator.clipboard){await navigator.clipboard.writeText(url);note.textContent='Invitación copiada';return;}}catch(err){if(err?.name==='AbortError')return;}note.textContent='No se pudo compartir desde este navegador.';});
 on('Pip',()=>togglePip());
 on('Fit',()=>element('fit').click());
 on('Landscape',()=>requestLandscape());
 on('Retry',()=>{close();element('reconnect').click();});on('Leave',()=>{close();element('disconnect').click();});
 on('First',()=>element('rotate').click());
 ipRemoteN('Volume').oninput=()=>{ipRemoteLevel=Math.max(0,Math.min(1,Number(ipRemoteN('Volume').value)/100||0));vid.volume=ipRemoteLevel;ipRemoteN('VolumeValue').textContent=Math.round(ipRemoteLevel*100)+'%';ipRemoteAudio(audioCtx);ipRemoteRefresh();};
 ipRemoteN('Brightness').oninput=()=>{const x=Math.max(40,Math.min(100,Number(ipRemoteN('Brightness').value)||100));vid.style.filter='brightness('+x/100+')';ipRemoteN('BrightnessValue').textContent=x+'%';};
 ipRemoteN('Captions').onchange=()=>{Array.from(vid.textTracks||[]).forEach((track,i)=>track.mode=i===Number(ipRemoteN('Captions').value)?'showing':'disabled');};
 ipRemoteN('Cinema').onchange=()=>{const clean=ipRemoteN('Cinema').checked;close();root.classList.toggle('ip-clean',clean);if(clean)element('remotePicture').focus?.({preventScroll:true});};
 const picture=element('remotePicture');if(picture){
  picture.onclick=ev=>{if(root.classList.contains('ip-clean')&&(!ev?.target?.closest||!ev.target.closest('button,input,select'))){root.classList.remove('ip-clean');ipRemoteN('Cinema').checked=false;}};
  picture.ondblclick=ev=>{if(root.classList.contains('chat-immersive')&&!ev?.target?.closest?.('button,input,select')){ev?.preventDefault?.();showRemoteChat(false);}};
  let tap=0,point=null;
  picture.addEventListener?.('pointerdown',ev=>{point=ev.pointerType==='touch'&&!ev.target?.closest?.('button,input,select')?{x:ev.clientX,y:ev.clientY,id:ev.pointerId}:null;});
  picture.addEventListener?.('pointercancel',()=>{point=null;tap=0;});
  picture.addEventListener?.('pointerup',ev=>{const p=point;point=null;if(!p||p.id!==ev.pointerId||Math.hypot(ev.clientX-p.x,ev.clientY-p.y)>18){tap=0;return;}const now=Date.now();if(root.classList.contains('chat-immersive')&&tap&&now-tap<300){tap=0;showRemoteChat(false);}else tap=now;});
 }
 ipRemoteRefresh();
}

let chatFingerprint='',chatSending=false,lastChatSeq=0;
function renderRemoteChat(messages){
  const feed=element('remoteChatFeed');
  if(!feed||!Array.isArray(messages))return;
  const safe=messages.slice(-64).filter(x=>x&&Number.isSafeInteger(x.seq)&&typeof x.name==='string'&&typeof x.text==='string');
  const latest=safe.length?safe[safe.length-1].seq:0;
  if(latest<lastChatSeq)return;
  const unread=latest>lastChatSeq;
  lastChatSeq=latest;
  if(unread&&element('remoteChat')?.hidden)element('remoteFullChat')?.setAttribute('data-unread','true');
  const fingerprint=JSON.stringify(safe);
  if(fingerprint===chatFingerprint)return;
  chatFingerprint=fingerprint;
  const nearBottom=feed.scrollHeight-feed.scrollTop-feed.clientHeight<60;
  const rows=safe.map(item=>{
    const p=document.createElement('p'),name=document.createElement('strong'),avatar=document.createElement('span'),time=document.createElement('time'),msg=document.createElement('span');
    avatar.className='ip-avatar';avatar.textContent=Array.from(item.name.trim()||'?')[0].toUpperCase();avatar.setAttribute('aria-hidden','true');
    name.textContent=item.name.slice(0,40);time.textContent=Number.isFinite(item.at)?new Date(item.at).toLocaleTimeString('es-ES',{hour:'2-digit',minute:'2-digit'}):'';
    msg.className='ip-chat-text';msg.textContent=item.text.slice(0,160);p.append(avatar,name,time,msg);return p;
  });
  feed.replaceChildren(...rows);
  if(nearBottom)feed.scrollTop=feed.scrollHeight;
}
function remoteIsImmersive(){
  return document.fullscreenElement===stage||stage.classList.contains('theater');
}
function remoteChatViewport(){
 const root=document.documentElement;if(!root?.style)return;
 const vv=window.visualViewport;
 if(vv&&Number.isFinite(vv.height)){
  root.style.setProperty('--chat-height',Math.round(vv.height)+'px');
  root.style.setProperty('--chat-top',Math.round(vv.offsetTop||0)+'px');
 }
 // Use the actual layout width, not the monitor's orientation (iframes and
 // split-screen Android windows may have different aspect ratios).
 const width=window.innerWidth||0,height=window.innerHeight||0;
 const keyboardFocused=document.activeElement?.tagName==='INPUT'||document.activeElement?.tagName==='TEXTAREA';
 const previous=root.getAttribute?.('data-stream-axis');
 const previousWidth=Number(root.getAttribute?.('data-stream-width'));
 const axis=keyboardFocused&&previous&&Math.abs(previousWidth-width)<32?previous:
  width>=481&&width>height?'wide':'tall';
 root.setAttribute?.('data-stream-axis',axis);
 root.setAttribute?.('data-stream-width',String(width));
 root.setAttribute?.('data-stream-compact',(vv?.height||height)<380?'true':'false');
}
window.visualViewport?.addEventListener('resize',remoteChatViewport);
window.visualViewport?.addEventListener('scroll',remoteChatViewport);
window.addEventListener?.('resize',remoteChatViewport);
window.screen?.orientation?.addEventListener?.('change',remoteChatViewport);
function syncRemoteChatPlacement(){
  remoteChatViewport();
  const panel=element('remoteChat'),container=element('remoteStream');
  if(!panel||!container)return;
  const immersive=remoteIsImmersive(),open=!panel.hidden;
  if(immersive&&open){
    if(panel.parentNode!==stage)stage.appendChild(panel);
    stage.classList.add('chat-immersive');
  }else{
    stage.classList.remove('chat-immersive');
    if(panel.parentNode===stage)container.appendChild(panel);
  }
  container.classList.toggle('chat-open',open&&!immersive);
  updateVideoLayout();
  if(typeof window.requestAnimationFrame==='function')window.requestAnimationFrame(updateVideoLayout);
  ipRemoteRefresh();
}
function showRemoteChat(open){
  const panel=element('remoteChat'),toggle=element('remoteChatToggle'),full=element('remoteFullChat');
  if(!panel||!toggle)return;
  if(open){ipRemoteClose();stage.classList.remove('ip-clean');if(ipRemoteN('Cinema'))ipRemoteN('Cinema').checked=false;}
  const wasHidden=panel.hidden;
  panel.hidden=!open;
  toggle.setAttribute('aria-expanded',String(open));
  if(full){
    full.setAttribute('aria-expanded',String(open));
    full.setAttribute('aria-label',open?'Cerrar chat lateral':'Abrir chat lateral');
    if(open)full.setAttribute('data-unread','false');
  }
  syncRemoteChatPlacement();
  if(open&&wasHidden){const feed=element('remoteChatFeed');if(feed)feed.scrollTop=feed.scrollHeight;}
}
async function sendRemoteChat(event){
  event.preventDefault();
  const input=element('remoteChatText'),button=element('remoteChatSend'),status=element('remoteChatStatus');
  const text=input.value.trim(),epoch=connectionEpoch,token=viewerToken;
  if(!text||text.length>160||!token||chatSending)return;
  chatSending=true;button.disabled=true;
  try{
    const response=await api('guest/chat',{method:'POST',authToken:token,body:{text}});
    if(epoch!==connectionEpoch)return;
    if(input.value.trim()===text)input.value='';
    renderRemoteChat(response.chat);status.textContent='Mensaje enviado';
  }catch(e){if(epoch===connectionEpoch)status.textContent='No enviado: '+e.message;}
  finally{if(epoch===connectionEpoch){chatSending=false;button.disabled=false;}}
}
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
  recoveryTimer=setTimeout(()=>{recoveryTimer=null;maybeRecover();},delay);
}
function missingVideoTooLong(){
  const bad=!video.srcObject||
    (typeof video.readyState==='number'&&video.readyState<2&&video.paused!==true);
  return !ipRemotePaused&&bad&&Date.now()-peerCreatedAt>25000;
}
function maybeRecover(){
  if(document.hidden===true||connecting||recovering||suppressAutoResume)return;
  const now=Date.now();
  if(peer&&peer.connectionState==='connected'&&!missingVideoTooLong()){
    // A live peer must never renegotiate just because the browser was hidden.
    if(!ipRemotePaused)video.play().catch(()=>{});return;
  }
  if(peer&&!['failed','disconnected','closed'].includes(peer.connectionState)&&
     now-peerCreatedAt<18000)return;
  const pin=tabPin();
  if(!pin)return;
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

function message(s){info.textContent=s;}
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
function clearTheater(){
  ipRemoteClose();stage.classList.remove('ip-clean');video.controls=true;
  stage.classList.remove('theater');
  if(document.body&&document.body.classList)document.body.classList.remove('remote-theater');
}
async function enterFullscreen(){
  clearTheater();
  if(stage.requestFullscreen){
    try{await stage.requestFullscreen();syncRemoteChatPlacement();updateVideoLayout();return true;}catch{}
  }
  // Native video-only fullscreen would remove the chat; use the custom surface.
  // Non-secure LAN / restricted browsers: CSS-only fullscreen fallback.
  stage.classList.add('theater');
  if(document.body&&document.body.classList)document.body.classList.add('remote-theater');
  syncRemoteChatPlacement();updateVideoLayout();
  return false;
}
async function exitFullscreen(){
  if(document.fullscreenElement===stage&&document.exitFullscreen){
    try{await document.exitFullscreen();}catch{}
  }
  clearTheater();syncRemoteChatPlacement();updateVideoLayout();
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
  if(ipRemotePaused||ipRemoteMuted)return;
  if (!audioCtx || audioCtx.state!=='running' || !(bytes instanceof ArrayBuffer) ||
      !bytes.byteLength || bytes.byteLength>4096 || (bytes.byteLength&1))return;
  const view=new DataView(bytes),count=bytes.byteLength/2,buf=audioCtx.createBuffer(1,count,48000);
  const out=buf.getChannelData(0);
  for(let i=0;i<count;i++)out[i]=view.getInt16(2*i,true)/32768;
  const now=audioCtx.currentTime;
  if(audioAt<now+0.02||audioAt>now+0.3)audioAt=now+0.08;
  const source=audioCtx.createBufferSource();
  source.buffer=buf;source.connect(ipRemoteAudio(audioCtx)||audioCtx.destination);
  try{source.start(audioAt);audioAt+=buf.duration;}catch{}
}
async function api(path,options={}) {
  // Pin the credentials at request creation. Old asynchronous responses must
  // never acquire the token of a newer PeerConnection.
  const auth=options.authToken===undefined?viewerToken:options.authToken;
  const response=await fetch(base+'/'+path,{
    method:options.method||'GET',
    headers:{...(options.body?{'Content-Type':'application/json'}:{}),
      ...(auth?{'Authorization':'Bearer '+auth}:{})},
    body:options.body?JSON.stringify(options.body):undefined,
    cache:'no-store',credentials:'omit',keepalive:!!options.keepalive,
    signal:typeof AbortSignal!=='undefined'&&AbortSignal.timeout?AbortSignal.timeout(8500):undefined
  });
  const data=await response.json().catch(()=>({}));
  if(!response.ok){
    const problem=Error(data.error||'Error HTTP '+response.status);
    problem.status=response.status;
    throw problem;
  }
  return data;
}
async function sendIce(candidate,epoch=connectionEpoch){
  if(closed||epoch!==connectionEpoch||!candidate||!candidate.candidate)return;
  if(iceQueue.length>=128){
    message('ICE saturado: sal y vuelve a entrar para renegociar.');return;
  }
  iceQueue.push({
    candidate:candidate.candidate,mid:candidate.sdpMid||'',
    line:candidate.sdpMLineIndex
  });
  await flushIce(epoch);
}
async function flushIce(epoch=connectionEpoch){
  if(iceSending||!remoteReady||closed||!viewerToken||epoch!==connectionEpoch)return;
  const token=viewerToken,queue=iceQueue;
  iceSending=true;
  try{
    while(queue.length&&!closed&&remoteReady&&epoch===connectionEpoch){
      const candidate=queue[0];
      try{await api('guest/candidate',{method:'POST',body:candidate,authToken:token});}
      catch(e){
        if(epoch===connectionEpoch)message('Reintentando candidatos ICE: '+e.message);
        break;
      }
      if(epoch!==connectionEpoch)return;
      queue.shift();
    }
  }finally{if(epoch===connectionEpoch)iceSending=false;}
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
  }catch{
    if(peer===connection&&!closed)message('● DIRECTO CONECTADO · WebRTC cifrado');
  }
}
async function poll(){
  if(!peer||closed||!viewerToken||pollBusy)return;
  const epoch=connectionEpoch,connection=peer,token=viewerToken;
  const current=()=>epoch===connectionEpoch&&peer===connection&&!closed;
  pollBusy=true;
  try{
    const data=await api('guest/poll',{authToken:token});
    if(!current())return;
    renderRemoteChat(data.chat);
    if(ipRemoteN('Count'))ipRemoteN('Count').textContent=Number.isFinite(data.viewers)?String(data.viewers):'—';
    if(element('ipRemoteChatCount'))element('ipRemoteChatCount').textContent=Number.isFinite(data.viewers)?data.viewers+' conectados':'Sala privada';ipRemoteRefresh();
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
      const entry={candidate:atob(c.data),sdpMid:c.mid||null,sdpMLineIndex:c.line};
      if(seenAnswer)await connection.addIceCandidate(entry).catch(()=>{});
      else if(pending.length<128)pending.push(entry);
    }
    if(current())await flushIce(epoch);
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
    message('Señalización interrumpida: '+e.message);
    if(e.status===403){
      // Server discarded the peer while Android throttled this background tab.
      disconnect(false,false,true);
      queueRecovery(2000);
    }else if(e.status===404||e.status===410){
      clearTabPin();
      disconnect(false,false,false);
      message('La sala ya no existe. Solicita un enlace nuevo.');
    }
  }finally{if(epoch===connectionEpoch)pollBusy=false;}
}
async function connect(auto=false){
  if(connecting||(peer&&!closed))return;
  if(!auto)suppressAutoResume=false;
  if(auto&&suppressAutoResume)return;
  const epoch=++connectionEpoch;
  connecting=true;
  let credentialsAccepted=false;
  const pin=element('pin').value.trim();
  if(!/^\d{6}$/.test(pin)){
    message('PIN incorrecto: deben ser seis cifras');connecting=false;return;
  }
  element('join').disabled=true;
  closed=false;
  video.muted=!!auto;ipRemoteMuted=video.muted; // Resume silently; sound always needs a user gesture.
  try{
    message('Validando PIN y negociando WebRTC…');
    const registration=await api('join',{method:'POST',
      body:{pin,resumeToken:storedPeerToken()},authToken:''});
    if(epoch!==connectionEpoch){
      await revokeSessionToken(registration.token);return;
    }
    credentialsAccepted=true;
    viewerToken=registration.token;
    peerId=registration.peerId;
    keepTabPin(pin);
    rememberPeerToken(registration.token);
    // AudioContext is enabled by the deliberate click, and closed at disconnect.
    const AudioContextClass=window.AudioContext||window.webkitAudioContext;
    if(AudioContextClass&&!auto){
      try{audioCtx=new AudioContextClass({sampleRate:48000});await audioCtx.resume();}
      catch{
        if(epoch===connectionEpoch&&audioCtx){
          audioCtx.close().catch(()=>{});audioCtx=null;
        }
      }
      if(epoch!==connectionEpoch)return;
    }
    const connection=new RTCPeerConnection({iceServers:registration.iceServers||[]});
    peer=connection;
    peerCreatedAt=Date.now();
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
      if(!ipRemotePaused)video.play().catch(()=>{
        if(peer===connection&&!closed)message('Pulsa Activar imagen y sonido.');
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
    await api('guest/offer',{method:'POST',body:{sdp:offer.sdp}});
    if(epoch!==connectionEpoch)return;
    remoteReady=true;
    for(const candidate of pendingLocal)sendIce(candidate,epoch);
    element('gate').hidden=true;
    stage.hidden=false;
    element('actions').hidden=false;
    element('quality').textContent=registration.turnConfigured?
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
      message(retry?'No hay señal temporalmente. Recuperando conexión…':
        'No se pudo conectar: '+e.message);
      if(retry)queueRecovery(e.status===429?60000:4200);
    }
  }finally{if(epoch===connectionEpoch)connecting=false;}
}
function disconnect(send=true,forget=false,preserveScreen=false){
  connectionEpoch++;
  closed=true;
  connecting=false;
  if(forget){suppressAutoResume=true;clearTabPin();}
  if(recoveryTimer!==null){clearTimeout(recoveryTimer);recoveryTimer=null;}
  if(timer!==null){clearInterval(timer);timer=null;}
  if(peer){try{peer.close()}catch{}peer=null;}
  if(audioCtx){try{audioCtx.close()}catch{}audioCtx=null;audioAt=0;}
  ipRemoteGain=null;ipRemoteContext=null;
  video.pause();video.srcObject=null;
  updateVideoLayout();
  const oldToken=viewerToken;
  viewerToken='';peerId='';remoteReady=false;pending=[];seenAnswer=false;
  // Never delay the user's UI by waiting for an unreachable network. An
  // authenticated resumeToken lets the server reclaim the old slot on retry.
  const leaving=send?revokeSessionToken(oldToken):Promise.resolve();
  iceQueue=[];iceSending=false;pollBusy=false;chatSending=false;
  if(element('remoteChatSend'))element('remoteChatSend').disabled=false;
  if(!preserveScreen){ipRemotePaused=false;ipRemoteMuted=true;ipRemoteClose();showRemoteChat(false);lastChatSeq=0;renderRemoteChat([]);if(element('remoteChatText'))element('remoteChatText').value='';}
  element('join').disabled=false;
  if(!preserveScreen){
    if(remoteIsImmersive())exitFullscreen();
    element('gate').hidden=false;stage.hidden=true;element('actions').hidden=true;
  }
  return leaving;
}
const fragment=new URLSearchParams(location.hash.slice(1));
const restoredPin=tabPin(),incomingPin=fragment.get('pin')||'';
if(/^\d{6}$/.test(incomingPin))element('pin').value=incomingPin;
else if(restoredPin)element('pin').value=restoredPin;
history.replaceState(null,'',location.pathname);
ipRemoteBind();
for(const [i,emoji] of ['❤️','🔥','👏','😮','😂'].entries()){
 element('ipRemoteReaction'+i)?.addEventListener('click',async()=>{
  if(!viewerToken||chatSending)return;const epoch=connectionEpoch,token=viewerToken;chatSending=true;
  try{const result=await api('guest/chat',{method:'POST',authToken:token,body:{text:emoji}});if(epoch===connectionEpoch)renderRemoteChat(result.chat);}
  catch(e){if(epoch===connectionEpoch)element('remoteChatStatus').textContent='No enviada: '+e.message;}
  finally{if(epoch===connectionEpoch)chatSending=false;}
 });
}
element('join').addEventListener('click',()=>connect(false));
element('remoteChatToggle')?.addEventListener('click',async()=>{
  if(!viewerToken)return;
  showRemoteChat(element('remoteChat').hidden);
});
element('remoteChatClose')?.addEventListener('click',()=>showRemoteChat(false));
element('remoteFullChat')?.addEventListener('click',()=>{
 if(!viewerToken)return;
 if(remoteIsImmersive())return showRemoteChat(element('remoteChat').hidden);
 return enterFullscreen().then(()=>{if(viewerToken&&remoteIsImmersive())showRemoteChat(true);});
});
element('remoteChatForm')?.addEventListener('submit',sendRemoteChat);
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
video.addEventListener('resize',()=>{updateVideoLayout();ipRemoteRefresh();});
if(typeof window.addEventListener==='function')
  window.addEventListener('resize',updateVideoLayout);
if(typeof document.addEventListener==='function')
  document.addEventListener('fullscreenchange',()=>{
    if(document.fullscreenElement!==stage)clearTheater();
    syncRemoteChatPlacement();updateVideoLayout();
  });
updateVideoLayout();
element('disconnect').addEventListener('click',()=>{
  disconnect(true,true);message('Has salido del directo.');
});
element('reconnect').addEventListener('click',async()=>{
  disconnect(true,false,true);
  await connect(false);
});
element('activate').addEventListener('click',async()=>{
  const AudioContextClass=window.AudioContext||window.webkitAudioContext;
  if(!audioCtx&&AudioContextClass){
    try{audioCtx=new AudioContextClass({sampleRate:48000});}catch{}
  }
  if(audioCtx&&audioCtx.state!=='running')await audioCtx.resume().catch(()=>{});
  video.muted=false;ipRemoteMuted=false;ipRemotePaused=false;ipRemoteAudio(audioCtx);ipRemoteRefresh();
  await video.play().catch(()=>message('Tu navegador no ha autorizado la reproducción.'));
});
document.addEventListener('visibilitychange',()=>{if(!document.hidden)maybeRecover();});
addEventListener('focus',()=>maybeRecover());
addEventListener('pageshow',event=>{if(event&&event.persisted)maybeRecover();});
addEventListener('pagehide',()=>disconnect(true,false,true));
