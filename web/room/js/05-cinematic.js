// Cinematic controls use the existing permission-checked transport, never an independent clock.
let cinemaLastTap=0,cinemaPointer=null,cinemaSuppressClickUntil=0,cinemaHintTimer=null,cinemaReactionTimer=null;
let cinemaDriftMs=null,cinemaDriftAt=0,cinemaPeopleFingerprint='',cinemaSocialReturn=null;
let cinemaAmbientAt=0,cinemaAmbientFrame=-1,cinemaAmbientCanvas=null,cinemaAmbientDisabled=false,cinemaDeviceFingerprint='',cinemaDisplayBusy=false;
function cinemaFloatReaction(value){
 const emoji=String(value||'');
 if(!['❤️','😂','👏','😮','🔥','❤'].includes(emoji))return;
 const layer=el('cinemaReactions'),item=document.createElement('span');
 item.className='cinema-floating-emoji';item.textContent=emoji;
 layer.replaceChildren(item);
 if(cinemaReactionTimer!==null)clearTimeout(cinemaReactionTimer);
 cinemaReactionTimer=setTimeout(()=>{layer.replaceChildren();cinemaReactionTimer=null},1800);
}
function cinemaInvoke(id){
 const button=el(id);
 if(!button.disabled&&typeof button.onclick==='function')button.onclick();
}
function cinemaCenterToggle(){
 cinemaInvoke(stage.classList.contains('cinema-pause-visible')?'pause':'play');
}
el('cinemaCenterPlay').onclick=event=>{event?.stopPropagation?.();cinemaCenterToggle();cinemaScheduleHide()};
if(el('cinemaSidePlay'))el('cinemaSidePlay').onclick=event=>{event?.stopPropagation?.();cinemaCenterToggle();};
el('cinemaCenterBack').onclick=event=>{event?.stopPropagation?.();cinemaInvoke('back');cinemaScheduleHide()};
el('cinemaCenterForward').onclick=event=>{event?.stopPropagation?.();cinemaInvoke('forward');cinemaScheduleHide()};
let cinemaSocialOwnTheater=false;
function syncSocialDialogMode(){
 if(!document.body.classList.contains('cinema-social-open'))return;
 const view=window.visualViewport;
 if(!view||!Number.isFinite(view.height)||view.height<=0)return;
 stage.style.setProperty('--cinema-visible-height',Math.floor(view.height)+'px');
 stage.style.setProperty('--cinema-visible-top',Math.max(0,Math.floor(view.offsetTop||0))+'px');
 const typing=document.activeElement===el('socialText');
 document.body.classList.toggle('cinema-chat-keyboard',typing&&(view.height<320||window.innerHeight-view.height>120));
}
function cinemaOpenSocial(pane){
 if(currentScreen!=='player')cinemaScreen('player');
 const tab=el(sideTabs[pane]);
 if(tab&&typeof tab.onclick==='function')tab.onclick();
 const dialog=el('cinemaSocialSheet'),panel=el('roomSide');
 if(!document.body.classList.contains('cinema-social-open')){
  cinemaSocialReturn=document.activeElement;
  cinemaSocialOwnTheater=!focusActive;
  if(cinemaSocialOwnTheater)enterCinema(false);
  document.body.classList.add('cinema-social-open');
  cinemaClearTimer();
  if(typeof dialog.appendChild==='function')dialog.appendChild(panel);
  if(!dialog.open&&typeof dialog.show==='function')dialog.show();
  else if(!dialog.open)dialog.setAttribute('open','');
 }
 el('cinemaChat').setAttribute('aria-expanded','true');
 el('cinemaPeople').setAttribute('aria-expanded',String(pane==='people'));
 cinemaShowControls();
 syncSocialDialogMode();
 updateCinemaTransport();
 el('cinemaSideClose').focus?.({preventScroll:true});
}
window.addEventListener('resize',syncSocialDialogMode);
window.visualViewport?.addEventListener('resize',syncSocialDialogMode);
window.visualViewport?.addEventListener('scroll',syncSocialDialogMode);
el('socialText').onfocus=syncSocialDialogMode;
el('socialText').onblur=()=>setTimeout(syncSocialDialogMode,0);
function cinemaCloseSocial(restoreFocus=true,restoreMode=true){
 const dialog=el('cinemaSocialSheet'),panel=el('roomSide'),anchor=el('cinemaSocialAnchor');
 const own=cinemaSocialOwnTheater,returnTo=cinemaSocialReturn;
 cinemaSocialOwnTheater=false;cinemaSocialReturn=null;
 document.body.classList.remove('cinema-social-open');
 document.body.classList.remove('cinema-chat-keyboard');
 if(dialog.open&&typeof dialog.close==='function')dialog.close();
 else dialog.removeAttribute?.('open');
 if(panel.parentNode===dialog&&anchor.parentNode)anchor.parentNode.insertBefore(panel,anchor.nextSibling);
 stage.style.removeProperty?.('--cinema-visible-height');
 stage.style.removeProperty?.('--cinema-visible-top');
 el('cinemaChat').setAttribute('aria-expanded','false');
 el('cinemaPeople').setAttribute('aria-expanded','false');
 if(own&&restoreMode)exitCinema();
 else cinemaScheduleHide();
 if(restoreFocus)returnTo?.focus?.({preventScroll:true});
}
el('cinemaPeople').onclick=()=>cinemaOpenSocial('people');
el('cinemaChat').onclick=()=>{
 if(document.body.classList.contains('cinema-social-open')&&el('roomSide').getAttribute('data-pane')==='chat')cinemaCloseSocial();
 else cinemaOpenSocial('chat');
};
el('cinemaSideClose').onclick=()=>cinemaCloseSocial();
el('cinemaSocialSheet').onclose=()=>{if(!el('cinemaSocialSheet').open&&document.body.classList.contains('cinema-social-open'))cinemaCloseSocial()};
el('cinemaInviteMore').onclick=()=>shareGuestInvitation(false);
el('cinemaDeviceInvite').onclick=()=>shareGuestInvitation(false);
el('cinemaDeviceCompanion').onclick=()=>shareGuestInvitation(true);
function cinemaRenderDevices(){
 const list=el('cinemaDeviceList'),state=lastState;
 el('cinemaDeviceInviteActions').hidden=!(roomAuthorized&&isHost&&/^\d{6}$/.test(joinPin||''));
 const tvs=Array.isArray(state?.participants)?state.participants.filter(p=>!p.owner&&String(p.capabilities||'').includes('device=tv')):[];
 const fingerprint=JSON.stringify([roomAuthorized,isHost,localVerified,state?.primaryDisplayId,state?.ended,cinemaDisplayBusy,tvs.map(p=>[p.id,p.name,p.state])]);
 if(fingerprint===cinemaDeviceFingerprint)return;
 cinemaDeviceFingerprint=fingerprint;
 const here=document.createElement('div');here.className='cinema-device-row';
 const name=document.createElement('strong');name.textContent='Este dispositivo';
 const status=document.createElement('small');status.textContent=localVerified?'Preparado':'Pendiente de activación';
 here.append(name,status);
 const rows=tvs.map(p=>{
  const row=document.createElement('div');row.className='cinema-device-row';
  const label=document.createElement('strong');label.textContent=String(p.name||'Android TV').slice(0,28);
  const primary=String(p.id)===String(state.primaryDisplayId||'');
  const ready=p.state==='ready'||p.state==='playing';
  const status=document.createElement('small');status.textContent=primary?'Pantalla principal · '+(p.state==='playing'?'reproduciendo':'esperando confirmación'):ready?'Preparada':'Preparando vídeo';
  row.append(label,status);
  if(isHost){
   const select=document.createElement('button');select.className='btn btn-quiet';select.type='button';
   select.textContent=primary?'Principal':'Continuar aquí';select.disabled=primary||!ready||!roomAuthorized||!!state.ended||cinemaDisplayBusy;
   select.onclick=()=>cinemaSelectDisplay(p.id);row.append(select);
  }
  return row;
 });
 if(!tvs.length){const empty=document.createElement('p');empty.className='cinema-setting-note';empty.textContent='No hay Android TV conectadas todavía.';rows.push(empty)}
 list.replaceChildren(here,...rows);
}
async function cinemaSelectDisplay(id){
 if(!pageActive||!roomAuthorized||!isHost||!lastState||lastState.ended||cinemaDisplayBusy)return;
 const candidate=(lastState.participants||[]).find(p=>p.id===id&&!p.owner&&String(p.capabilities||'').includes('device=tv')&&['ready','playing'].includes(p.state));
 if(!candidate)return;
 const epoch=pageEpoch,sourceEpoch=lastState.sourceEpoch,generation=lastState.stateGeneration;
 const current=()=>pageActive&&pageEpoch===epoch&&roomAuthorized&&isHost;
 cinemaDisplayBusy=true;cinemaRenderDevices();
 try{
  const response=await roomJson('/api/display/'+token,{method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded','X-Cinema-Control':'1','X-Cinema-Owner':ownerKey},body:new URLSearchParams({action:'select',id}),credentials:'same-origin',cache:'no-store'});
  if(!current())return;
  if(!response.ok||!response.data)throw Error('No se pudo conectar con la pantalla.');
  await apply(response.data,true);
  if(!current())return;
  const state=lastState;
  // Do not start an obsolete source after another device changed the room.
  if(state?.primaryDisplayId===id&&state.sourceEpoch===sourceEpoch&&state.stateGeneration===generation&&!state.playing&&!state.ended&&Number.isFinite(state.position))await command('play',state.position);
  if(current())show('Pantalla principal solicitada. Comprueba la imagen en tu televisor.');
 }catch(e){if(current())show('No se pudo conectar con la pantalla. Comprueba que sigue en la sala.',true)}
 finally{if(pageEpoch===epoch){cinemaDisplayBusy=false;cinemaRenderDevices()}}
}
function cinemaPaintAmbient(){
 if(document.hidden||!pageActive||isYouTube||!mediaReady||!video.videoWidth||!video.videoHeight||currentScreen!=='player'||
    !el('cinemaAmbient').checked||cinemaAmbientDisabled||Date.now()-cinemaAmbientAt<((mediaPolicy.pressure||latencyPolicy.pressure)?6000:1800))return;
 if(typeof window.matchMedia==='function'&&window.matchMedia('(prefers-reduced-motion: reduce)').matches)return;
 const frame=video.currentTime;
 if(frame===cinemaAmbientFrame)return;
 cinemaAmbientFrame=frame;cinemaAmbientAt=Date.now();
 try{
  if(!cinemaAmbientCanvas){cinemaAmbientCanvas=document.createElement('canvas');cinemaAmbientCanvas.width=12;cinemaAmbientCanvas.height=8}
  const ctx=cinemaAmbientCanvas.getContext('2d',{willReadFrequently:true});if(!ctx){cinemaAmbientDisabled=true;return}
  ctx.drawImage(video,0,0,12,8);
  const pixels=ctx.getImageData(0,0,12,8).data;let r=0,g=0,b=0;
  for(let i=0;i<pixels.length;i+=4){r+=pixels[i];g+=pixels[i+1];b+=pixels[i+2]}
  stage.style.setProperty('--cinema-ambient','rgba('+Math.round(r/96)+','+Math.round(g/96)+','+Math.round(b/96)+',.16)');
 }catch(e){cinemaAmbientDisabled=true;stage.style.setProperty('--cinema-ambient','transparent')}
}
function cinemaSetVolume(value){
 const level=Math.max(0,Math.min(100,Number(value)||0));
 if(isYouTube){if(!yt||typeof yt.setVolume!=='function')return;try{yt.setVolume(level)}catch(e){return}}
 else{try{video.volume=level/100}catch(e){return}}
 el('cinemaVolume').value=String(isYouTube&&yt&&typeof yt.getVolume==='function'?yt.getVolume():!isYouTube&&Number.isFinite(video.volume)?Math.round(video.volume*100):level);
 if(el('imperialInlineVolume'))el('imperialInlineVolume').value=el('cinemaVolume').value;
}
function cinemaSetBrightness(value){
 if(isYouTube)return;
 const brightness=Math.max(40,Math.min(100,Number(value)||100));
 el('cinemaBrightness').value=String(brightness);
 video.style.setProperty('--cinema-brightness',String(brightness/100));
}
function cinemaHint(text){
 const hint=el('cinemaGestureHint');hint.textContent=text;hint.hidden=false;
 if(cinemaHintTimer!==null)clearTimeout(cinemaHintTimer);
 cinemaHintTimer=setTimeout(()=>{hint.hidden=true;cinemaHintTimer=null},800);
}
function cinemaRefreshSettings(){
 const volume=el('cinemaVolume');
 volume.disabled=isYouTube?!(yt&&typeof yt.setVolume==='function'):!mediaReady;
 volume.value=String(isYouTube?(yt&&typeof yt.getVolume==='function'?yt.getVolume():100):Math.round((Number.isFinite(video.volume)?video.volume:1)*100));
 el('cinemaBrightnessRow').hidden=isYouTube;
 el('cinemaAmbientRow').hidden=isYouTube;
 const audioTracks=!isYouTube&&video.audioTracks?Array.from(video.audioTracks):[];
 const audio=el('cinemaAudio');el('cinemaAudioRow').hidden=audioTracks.length<2;
 if(audioTracks.length>1){audio.replaceChildren(...audioTracks.map((track,index)=>{const item=document.createElement('option');item.value=String(index);item.textContent=track.label||track.language||'Pista '+(index+1);return item}));audio.value=String(audioTracks.findIndex(track=>track.enabled));}
 cinemaRenderDevices();
 const tracks=!isYouTube&&video.textTracks?Array.from(video.textTracks):[];
 const options=el('cinemaSubtitles');el('cinemaSubtitlesRow').hidden=!tracks.length;
 if(tracks.length){
  const off=document.createElement('option');off.value='-1';off.textContent='Desactivados';
  const entries=tracks.map((track,index)=>{const item=document.createElement('option');item.value=String(index);item.textContent=track.label||track.language||'Pista '+(index+1);return item});
  options.replaceChildren(off,...entries);options.value=String(tracks.findIndex(track=>track.mode==='showing'));
 }
 el('cinemaQualityHelp').hidden=!quality.hidden;
 setTextIfChanged(el('cinemaQualityHelp'),isYouTube?'Según el reproductor de YouTube':'Según la fuente');
 setTextIfChanged(el('cinemaSyncValue'),cinemaDriftMs!==null&&Date.now()-cinemaDriftAt<5000?Math.round(cinemaDriftMs)+' ms · desfase estimado':'Sin medir');
}
el('cinemaVolume').oninput=()=>cinemaSetVolume(el('cinemaVolume').value);
if(el('imperialInlineVolume'))el('imperialInlineVolume').oninput=()=>cinemaSetVolume(el('imperialInlineVolume').value);
if(el('imperialInlineCC'))el('imperialInlineCC').onclick=()=>{el('cinemaSettings').onclick();el('cinemaSubtitlesRow').scrollIntoView?.({block:'nearest'});};
el('cinemaAmbient').onchange=()=>{if(!el('cinemaAmbient').checked)stage.style.setProperty('--cinema-ambient','transparent');else{cinemaAmbientFrame=-1;cinemaAmbientAt=0;cinemaPaintAmbient()}};
el('cinemaAudio').onchange=()=>{if(!isYouTube&&video.audioTracks)Array.from(video.audioTracks).forEach((track,index)=>{track.enabled=index===Number(el('cinemaAudio').value)})};
el('cinemaBrightness').oninput=()=>cinemaSetBrightness(el('cinemaBrightness').value);
el('cinemaSubtitles').onchange=()=>{
 if(isYouTube||!video.textTracks)return;
 const chosen=Number(el('cinemaSubtitles').value);
 Array.from(video.textTracks).forEach((track,index)=>{track.mode=index===chosen?'showing':'disabled'});
};
el('cinemaSyncNow').onclick=()=>{cinemaInvoke('sync');cinemaRefreshSettings()};
el('cinemaTVSettings').onclick=()=>{if(focusActive)exitCinema();cinemaInvoke('tvModeToggle');cinemaCloseSettings()};
function cinemaCloseSettings(){
 const dialog=el('cinemaSettingsSheet');
 if(typeof dialog.close==='function'&&dialog.open)dialog.close();
 else dialog.removeAttribute?.('open');
 cinemaScheduleHide();
}
el('cinemaSettings').onclick=()=>{
 cinemaRefreshSettings();cinemaClearTimer();
 const dialog=el('cinemaSettingsSheet');
 if(typeof dialog.showModal==='function'){if(!dialog.open)dialog.showModal()}
 else dialog.setAttribute('open','');
};
el('cinemaSettingsClose').onclick=cinemaCloseSettings;
el('cinemaTheaterSettings').onclick=()=>el('cinemaSettings').onclick();
el('cinemaDevices').onclick=()=>{el('cinemaSettings').onclick();el('cinemaDevicePanel').open=true;el('cinemaDevicePanel').scrollIntoView?.({block:'nearest'});};
el('cinemaSettingsSheet').onclose=()=>cinemaScheduleHide();
const imperialActions={
 imperialRailMoments:()=>cinemaOpenSocial('moments'),imperialRailIntelligence:()=>{el('imperialIntelligence').scrollIntoView?.({block:'nearest'});},
 imperialRailRoom:()=>cinemaOpenSocial('chat'),imperialRailSettings:()=>el('cinemaSettings').onclick(),
 imperialDiagnostics:()=>{cinemaScreen('info');el('infoDiagnostics').onclick()},
 imperialCardMoments:()=>cinemaOpenSocial('moments'),imperialCardIntelligence:()=>el('imperialDiagnostics').onclick(),
 imperialCardContinuity:()=>{el('cinemaCompass').open=true;el('cinemaCompass').scrollIntoView?.({block:'nearest'})},
 imperialCardGuardian:()=>{el('cinemaCompass').open=true;el('cinemaCompass').scrollIntoView?.({block:'nearest'})},
 imperialCardEverywhere:()=>el('cinemaDevices').onclick(),
 imperialCardZeroConfig:()=>roomAuthorized&&isHost?shareGuestInvitation(false):cinemaOpenSocial('people'),
 imperialCardOfflineFirst:()=>{cinemaScreen('info');el('infoHelp').onclick()},
 imperialCardSocial:()=>cinemaOpenSocial('chat'),
 imperialIntroWatch:()=>el('stage').scrollIntoView?.({block:'nearest'}),imperialIntroChat:()=>cinemaOpenSocial('chat'),
 imperialIntroMoment:()=>cinemaOpenSocial('moments'),imperialIntroDevices:()=>el('cinemaDevices').onclick(),
 imperialIntroQuality:()=>el('imperialIntelligence').scrollIntoView?.({block:'nearest'}),imperialIntroPrivacy:()=>cinemaOpenSocial('people')
};
for(const [id,action] of Object.entries(imperialActions))if(el(id))el(id).onclick=action;
screen.onpointerdown=event=>{
 if(!focusActive||isYouTube||controlsLocked||!mediaReady||event.target!==video)return;
 const box=screen.getBoundingClientRect();
 cinemaPointer={id:event.pointerId,x:event.clientX,y:event.clientY,side:event.clientX-box.left<((box.right-box.left)/2)?'left':'right'};
};
screen.onpointercancel=()=>{cinemaPointer=null};
screen.onpointerup=event=>{
 const start=cinemaPointer;cinemaPointer=null;
 if(!start||event.pointerId!==start.id||!focusActive||controlsLocked||isYouTube)return;
 const dx=event.clientX-start.x,dy=event.clientY-start.y;
 if(Math.max(Math.abs(dx),Math.abs(dy))>=34){
  cinemaSuppressClickUntil=Date.now()+450;
  if(Math.abs(dx)>Math.abs(dy)){
   if(roomControlsAllowed()&&!liveNow()&&mediaReady){const delta=Math.round(dx/5);command('seek',limitTime(timeNow()+delta));cinemaHint((delta>0?'+':'')+delta+' s')}
  }else if(start.side==='left'){
   cinemaSetBrightness(Number(el('cinemaBrightness').value||100)-Math.round(dy/2));
   cinemaHint('Luz '+el('cinemaBrightness').value+'%');
  }else{
   cinemaSetVolume(Math.round((Number.isFinite(video.volume)?video.volume:1)*100)-Math.round(dy/2));
   cinemaHint('Volumen '+el('cinemaVolume').value+'%');
  }
  cinemaShowControls();return;
 }
 const now=Date.now();
 if(now-cinemaLastTap<300){cinemaSuppressClickUntil=now+350;cinemaLastTap=0;cinemaCenterToggle();cinemaShowControls()}
 else cinemaLastTap=now;
};
function cinemaClearTimer(){
 if(cinemaHideTimer!==null){clearTimeout(cinemaHideTimer);cinemaHideTimer=null}
}
function cinemaHideControls(){
 if(!focusActive)return;
 cinemaClearTimer();
 stage.classList.remove('controls-visible');
 el('controlReveal').setAttribute('aria-expanded','false');
 el('controlReveal').setAttribute('aria-label',controlsLocked?'Desbloquear y mostrar controles':'Mostrar controles de cine');
 el('railCaption').textContent=controlsLocked?'Bloqueado · tocar para abrir':'Toca para controles';
}
function cinemaCanAutoHide(){
 return focusActive&&!controlsPinned&&!controlsLocked&&!seekController?.isDragging()&&!el('cinemaSettingsSheet').open&&!document.body.classList.contains('cinema-social-open');
}
function cinemaScheduleHide(){
 cinemaClearTimer();
 if(!cinemaCanAutoHide())return;
 cinemaHideTimer=setTimeout(()=>{if(cinemaCanAutoHide())cinemaHideControls();else cinemaClearTimer()},3500);
}
function cinemaShowControls(){
 if(!focusActive)return;
 controlsLocked=false;
 stage.classList.add('controls-visible');
 el('controlReveal').setAttribute('aria-expanded','true');
 el('controlReveal').setAttribute('aria-label','Ocultar controles de cine');
 el('railCaption').textContent='Ocultar controles';
 cinemaScheduleHide();
}
function exitCinema(){
 if(document.body.classList.contains('cinema-social-open'))cinemaCloseSocial(false,false);
 cinemaClearTimer();
 focusActive=false;controlsPinned=false;controlsLocked=false;nativeFullscreenSeen=false;
 stage.classList.remove('controls-visible');
 document.body.classList.remove('theater-open');
 el('controlReveal').setAttribute('aria-expanded','false');
 el('full').setAttribute('aria-pressed','false');
 el('dockPin').setAttribute('aria-pressed','false');
 el('dockPin').textContent='◎ Fijar';
 if(document.fullscreenElement===stage&&document.exitFullscreen){
  try{const promise=document.exitFullscreen();if(promise&&promise.catch)promise.catch(()=>{})}catch(e){}
 }
}
el('fitMode').hidden=isYouTube;
el('fitMode').onclick=()=>{
 if(isYouTube)return;
 const cover=!stage.classList.contains('video-cover');
 stage.classList.toggle('video-cover',cover);
 el('fitMode').setAttribute('aria-pressed',cover?'true':'false');
 el('fitMode').textContent=cover?'▧ Rellenar':'▣ Encajar';
};
function enterCinema(native=true){
 // Keep the IFrame itself unobstructed; video occupies every available pixel
 // except a thin, separately placed edge rail to open our own controls.
 focusActive=true;controlsPinned=false;controlsLocked=false;
 document.body.classList.add('theater-open');
 stage.classList.remove('controls-visible');
 el('full').setAttribute('aria-pressed','true');
 el('dockPin').setAttribute('aria-pressed','false');
 el('dockPin').textContent='◎ Fijar';
 cinemaHideControls();
 // Fullscreen API is restricted on many http://192.168.x.y origins.
 // Attempt only when exposed; otherwise our 100dvh CSS theater is functional.
 if(native&&document.fullscreenEnabled&&stage.requestFullscreen){
  try {
   const promise=stage.requestFullscreen();
   if(promise&&promise.catch)promise.catch(()=>{});
  }catch(e){}
 }
}
el('full').onclick=()=>{if(focusActive)exitCinema();else enterCinema()};
el('closeTheater').onclick=exitCinema;
el('theaterExit').onclick=exitCinema;
el('controlReveal').onclick=()=>{
 if(!focusActive)return;
 if(stage.classList.contains('controls-visible'))cinemaHideControls();
 else cinemaShowControls();
};
el('dockPin').onclick=()=>{
 if(!focusActive)return;
 controlsPinned=!controlsPinned;controlsLocked=false;
 el('dockPin').setAttribute('aria-pressed',controlsPinned?'true':'false');
 el('dockPin').textContent=controlsPinned?'● Fijado':'◎ Fijar';
 if(controlsPinned){cinemaClearTimer();stage.classList.add('controls-visible');}
 else cinemaScheduleHide();
};
el('dockLock').onclick=()=>{
 if(!focusActive)return;
 controlsPinned=false;controlsLocked=true;
 el('dockPin').setAttribute('aria-pressed','false');
 el('dockPin').textContent='◎ Fijar';
 cinemaHideControls();
};
// YouTube lives in a cross-origin iframe: parent page cannot receive taps
// inside the iframe. The 34px edge rail always remains accessible instead.
screen.onclick=()=>{if(Date.now()<cinemaSuppressClickUntil)return;if(focusActive&&!isYouTube&&!controlsLocked){
 if(stage.classList.contains('controls-visible'))cinemaHideControls();
 else cinemaShowControls();
}};
el('cinemaDock').onpointerdown=()=>cinemaScheduleHide();
document.addEventListener('fullscreenchange',()=>{
 if(document.fullscreenElement===stage){nativeFullscreenSeen=true;return}
 if(nativeFullscreenSeen&&focusActive)exitCinema();
});
function setTvMode(enabled){
 document.body.classList.toggle('tv-mode',!!enabled);
 const button=el('tvModeToggle');
 button.setAttribute('aria-pressed',enabled?'true':'false');
 button.textContent=enabled?'◀ Vista normal':'▣ Vista TV';
}
el('tvModeToggle').onclick=()=>setTvMode(!document.body.classList.contains('tv-mode'));
function visibleRemoteControls(){
 if(typeof document.querySelectorAll!=='function')return [];
 const gate=el('accessGate');
 const selector=!gate.hidden?'#accessGate input, #accessGate button':
  '.app button, .app input, .app select, .app a[href]';
 return Array.from(document.querySelectorAll(selector)).filter(node=>
  !node.disabled&&!node.hidden&&
  (typeof node.getClientRects!=='function'||node.getClientRects().length>0));
}
function moveRemoteFocus(direction){
 const nodes=visibleRemoteControls();
 if(!nodes.length)return false;
 const active=document.activeElement;
 if(!nodes.includes(active)){
  const fallback=nodes.find(node=>node.id==='activateNow')||nodes.find(node=>node.id==='join')||nodes[0];
  if(typeof fallback.focus==='function')fallback.focus();
  return true;
 }
 if(typeof active.getBoundingClientRect!=='function')return false;
 const origin=active.getBoundingClientRect();
 const ax=(origin.left+origin.right)/2,ay=(origin.top+origin.bottom)/2;
 const horizontal=direction==='ArrowLeft'||direction==='ArrowRight';
 const sign=(direction==='ArrowRight'||direction==='ArrowDown')?1:-1;
 let winner=null,lowest=Infinity;
 for(const node of nodes){
  if(node===active||typeof node.getBoundingClientRect!=='function')continue;
  const r=node.getBoundingClientRect();
  const dx=(r.left+r.right)/2-ax,dy=(r.top+r.bottom)/2-ay;
  const main=(horizontal?dx:dy)*sign;
  if(main<=3)continue;
  const side=Math.abs(horizontal?dy:dx);
  const score=main+side*2.5;
  if(score<lowest){lowest=score;winner=node}
 }
 if(!winner)return false;
 if(typeof winner.focus==='function')winner.focus();
 if(typeof winner.scrollIntoView==='function')winner.scrollIntoView({block:'nearest',inline:'nearest'});
 return true;
}
document.addEventListener('keydown',event=>{
 if(event.key==='Escape'&&el('cinemaSettingsSheet').open){cinemaCloseSettings();return}
 if(event.key==='Escape'&&document.body.classList.contains('cinema-social-open')){cinemaCloseSocial();return}
 if(event.key==='Escape'&&focusActive){exitCinema();return}
 if(['INPUT','TEXTAREA','SELECT'].includes(document.activeElement?.tagName))return;
 if(event.key==='t'||event.key==='T'){
  event.preventDefault();setTvMode(!document.body.classList.contains('tv-mode'));
 }else if(['ArrowLeft','ArrowRight','ArrowUp','ArrowDown'].includes(event.key)&&
  (document.body.classList.contains('tv-mode')||
   (typeof window.matchMedia==='function'&&
    window.matchMedia('(min-width:760px) and (hover:none)').matches))){
  if(!document.body.classList.contains('tv-mode'))setTvMode(true);
  if(moveRemoteFocus(event.key))event.preventDefault();
 }else if(event.key==='f'||event.key==='F'){
  event.preventDefault();if(focusActive)exitCinema();else enterCinema();
 }else if(focusActive&&(event.key==='c'||event.key==='C')){
  event.preventDefault();
  if(stage.classList.contains('controls-visible'))cinemaHideControls();
  else cinemaShowControls();
 }
});
window.addEventListener('focus',()=>{
 poll(true);openRealtime();
 if(roomAuthorized)refreshLiveStatus();
});
window.addEventListener('pageshow',event=>{
 // Back/forward cache restores JS state, not a valid WebRTC peer or decoder.
 if(!event||!event.persisted)return;
 pageActive=true;
 // BFCache may retain WebRTC state after Android disposed the decoder.
 if(livePc)leaveLive(false);
 liveAutoRetryAt=0;
 if(roomAuthorized){
  openRealtime();poll(true);refreshLiveStatus();
  if(playerInitialized&&(format==='hls'||format==='dash'))initialize();
 }else if(joinPin)enterPrivateRoom(joinPin);
});
window.addEventListener('pagehide',()=>{
 pageActive=false;++pageEpoch;
 roomQueue.reset();
 compassConfirmedAt=null;compassObservation=compassStall(compassObservation,{active:false});
 socialSending=false;
 joinAttemptInProgress=false;setAccessBusy(false);
 invitationBusy=false;cinemaDisplayBusy=false;cinemaDeviceFingerprint='';inviteFeedback('');
 seekController?.reset();cinemaClearTimer();
 for(const request of pageRequests)request.abort();
 pageRequests.clear();
 polling=false;liveStatusBusy=false;presenceBusy=false;presencePending=false;presenceFlight=null;++playAttempt;
 if(format==='hls'||format==='dash')++sourceGeneration;
 // Release only this receiver; do NOT set the user's opt-out on refresh.
 leaveLive();
 if(hls){hls.destroy();hls=null}
 if(dash){try{dash.reset()}catch(e){}dash=null}
 if(reconnectTimer!==null){clearTimeout(reconnectTimer);reconnectTimer=null}
 realtimeOnline=false;
 if(realtime){const socket=realtime;realtime=null;try{socket.close()}catch(e){}}
});
// Android browser tab suspension does not necessarily emit pagehide.
 // Resume state/presence immediately without rebuilding a healthy decoder.
 document.addEventListener('visibilitychange',()=>{
  if(document.hidden){compassConfirmedAt=null;compassObservation=compassStall(compassObservation,{active:false});return;}
  if(!pageActive||!roomAuthorized)return;
  openRealtime();poll(true);refreshLiveStatus();sendPresence(true);
  updateProgress();
 });
 window.addEventListener('online',()=>{
  if(document.hidden||!pageActive||!roomAuthorized)return;
  openRealtime();poll(true);refreshLiveStatus();sendPresence(true);
 });
setInterval(()=>{
 if(document.hidden||!pageActive)return;
 const now=Date.now();
 if(realtimeOnline&&realtime&&realtime.readyState===1&&now-lastTransportPing>2500){
  lastTransportPing=now;
  try{realtime.send('ping:'+Math.round(performance.now()))}catch(e){}
 }
 const needsFallback=!realtimeOnline||now-lastRealtimeAt>2600;
 if((needsFallback&&now-lastHttpPollAt>adaptivePollDelay(httpFailures))||now-lastHttpPollAt>8000)poll();
 if(roomAuthorized&&now-lastLiveProbe>(livePc||liveWasActive?900:2200)){
  lastLiveProbe=now;refreshLiveStatus()
 }
 if(livePc&&roomDiagnostics.isOpen())sampleRtcStats();
 sampleAdaptiveMedia();updateProgress();sendPresence();refreshDiagnostics();refreshCompass();
},500);
activationPanel();
if(joinPin){el('pinInput').value=joinPin;enterPrivateRoom(joinPin)}
else{setAccessGate(true,true);el('pinMessage').textContent='Escribe el código de 6 números que aparece en el móvil del anfitrión.'}
