// Construct only a guest invitation from the current room, never from location.href.
// @room-policy guestInvitation (generated; edit web/room/presentation-policy.cjs)
function guestInvitation(origin,room,pin,companion=false){
 if(typeof origin!=='string'||!/^https?:\/\/[^\/?#@]+$/.test(origin)||typeof room!=='string'||!room||typeof pin!=='string'||!/^\d{6}$/.test(pin))return '';
 return origin+'/room/'+encodeURIComponent(room)+'#pin='+encodeURIComponent(pin)+(companion?'&view=companion':'');
}
let invitationBusy=false;
function inviteFeedback(message){
 for(const id of ['cinemaInviteStatus','cinemaDeviceInviteStatus','compassInviteStatus'])if(el(id))setTextIfChanged(el(id),message);
}
async function shareGuestInvitation(companion=false){
 if(!pageActive||!roomAuthorized||!isHost||invitationBusy)return;
 const pin=joinPin,epoch=pageEpoch,url=guestInvitation(window.location.origin,token,pin,companion);
 if(!url)return;
 const current=()=>pageActive&&pageEpoch===epoch&&roomAuthorized&&isHost&&joinPin===pin;
 invitationBusy=true;inviteFeedback('');
 try{
  try{
   if(typeof navigator!=='undefined'&&typeof navigator.share==='function'){
    await navigator.share({title:companion?'CINEMA PRO · Segunda pantalla':'CINEMA PRO · Sala privada',url});
    if(current())inviteFeedback('Invitación compartida.');return;
   }
  }catch(error){if(error?.name==='AbortError'||!current())return;}
  if(!current())return;
  try{
   if(typeof navigator!=='undefined'&&typeof navigator.clipboard?.writeText==='function'){
    await navigator.clipboard.writeText(url);
    if(current())inviteFeedback('Invitación copiada.');return;
   }
  }catch(error){if(!current())return;}
  if(current()&&typeof window.prompt==='function')window.prompt('Copia este enlace y compártelo solo con personas de confianza',url);
 }finally{if(pageEpoch===epoch)invitationBusy=false;}
}
if(el('compassCompanion'))el('compassCompanion').onclick=()=>shareGuestInvitation(true);
// @room-policy momentTime (generated; edit web/room/policy.cjs)
function momentTime(seconds){
 const value=Math.floor(seconds),h=Math.floor(value/3600),m=Math.floor(value/60)%60,s=value%60;
 return (h?h+':':'')+String(m).padStart(2,'0')+':'+String(s).padStart(2,'0');
}
let momentFingerprint='',imperialMomentFingerprint='';
// @room-policy imperialPins (generated; edit web/room/policy.cjs)
function imperialPins(events,sourceId,duration){
 if(!Number.isFinite(duration)||duration<=0||!Number.isSafeInteger(sourceId))return [];
 const positions=new Set();
 for(const event of (Array.isArray(events)?events:[])){if(event?.kind==='moment'&&event.sourceId===sourceId&&Number.isSafeInteger(event.positionSeconds)&&event.positionSeconds>=0&&event.positionSeconds<=duration)positions.add(event.positionSeconds);}
 return [...positions].sort((a,b)=>a-b).slice(0,24).map(t=>({time:t,percent:t/duration*100}));
}
function renderImperialPins(duration){
 const layer=el('imperialMomentPins');if(!layer)return;
 const pins=imperialPins(lastState?.social?.events||[],activeSourceId,duration);
 const key=JSON.stringify(pins);if(key===imperialMomentFingerprint)return;imperialMomentFingerprint=key;
 layer.replaceChildren(...pins.map(pin=>{const dot=document.createElement('span');dot.className='imperial-pin';dot.style.setProperty('--pin-position',pin.percent+'%');return dot;}));
}
function renderMoments(events,enabled){
 const list=el('cinemaMomentList'),count=el('cinemaMomentCount');
 if(!list||!count)return;
 const moments=events.filter(item=>item.kind==='moment'&&Number.isSafeInteger(item.positionSeconds)&&item.positionSeconds>=0&&item.positionSeconds<=86400).slice(-24).reverse();
 const fingerprint=JSON.stringify(moments.map(item=>[item.id,item.sourceId,item.positionSeconds,item.text,item.name]));
 if(momentFingerprint===fingerprint)return;
 momentFingerprint=fingerprint;
 count.textContent=String(moments.length);
 const rows=moments.map(item=>{
  const row=document.createElement('div');row.className='cinema-moment-row';
  const time=document.createElement('span');time.className='cinema-moment-time';time.textContent=momentTime(item.positionSeconds);
  const label=document.createElement('span');label.className='cinema-moment-label';
  label.textContent=String(item.text||'Vídeo').slice(0,144)+' · '+String(item.name||'Invitado').slice(0,56);
  row.append(time,label);return row;
 });
 if(!rows.length){const empty=document.createElement('p');empty.className='social-empty';empty.textContent='Todavía no hay momentos.';rows.push(empty);}
 list.replaceChildren(...rows);
}
// @room-policy canMarkMoment (generated; edit web/room/policy.cjs)
function canMarkMoment(shared){
 return !!(shared?.social?.enabled!==false&&Number.isSafeInteger(shared?.sourceEpoch)&&shared.sourceEpoch>0&&['mp4','webm','mkv','ts','youtube'].includes(shared?.source?.format));
}
function updateMomentControls(shared){
 const allowed=roomAuthorized&&canMarkMoment(shared);
 for(const id of ['markWatchMoment','markPartyMoment'])if(el(id)){
  el(id).disabled=!allowed;
  el(id).title=allowed?'Guardar el instante de la sala':'Disponible en vídeos compatibles cuando la interacción está activa';
 }
}
// @room-policy chatIsNearBottom (generated; edit web/room/policy.cjs)
function chatIsNearBottom(metrics){
 return Math.max(0,Number(metrics.scrollHeight)||0)-Math.max(0,Number(metrics.clientHeight)||0)-Math.max(0,Number(metrics.scrollTop)||0)<=36;
}
// @room-policy chatScrollTarget (generated; edit web/room/policy.cjs)
function chatScrollTarget({nearBottom,previousTop,height,clientHeight,anchorBefore,anchorAfter}){
 const max=Math.max(0,height-clientHeight);
 const target=nearBottom?height:Number.isFinite(anchorBefore)&&Number.isFinite(anchorAfter)?previousTop+anchorAfter-anchorBefore:previousTop;
 return Math.max(0,Math.min(max,Number.isFinite(target)?target:0));
}
function updateChatCatchUp(){
 const button=el('socialCatchUp');if(!button)return;
 button.hidden=chatPending===0;
 if(chatPending>0)setTextIfChanged(button,'↓ '+(chatPending>=99?'99+':chatPending)+' nuevos · Ir al final');
}
function readChatBottom(){
 const feed=el('socialFeed');feed.scrollTop=feed.scrollHeight;
 chatPending=0;updateChatCatchUp();
}
if(el('socialCatchUp'))el('socialCatchUp').onclick=()=>{readChatBottom();el('socialFeed').focus?.({preventScroll:true})};
el('socialFeed').onscroll=()=>{if(chatIsNearBottom(el('socialFeed'))&&chatPending>0){chatPending=0;updateChatCatchUp()}};
function renderSocial(shared){
 if(!shared||!shared.social||!Array.isArray(shared.social.events))return;
 const state=shared.social,revision=Number(state.revision),enabled=state.enabled!==false;
 if(!Number.isSafeInteger(revision)||socialRevisionSeen>=revision)return;
 el('socialLiveChip').textContent=enabled?'● Disponible':'○ En pausa';
 el('socialModeration').hidden=!isHost;
 el('socialToggle').textContent=enabled?'Pausar chat y reacciones':'Activar chat y reacciones';
 el('socialText').disabled=!enabled;
 el('socialSend').disabled=!enabled;
 for(const id of Object.keys(socialReactions))el(id).disabled=!enabled;
 const events=state.events.filter(item=>item&&Number.isSafeInteger(item.id));
 renderMoments(events,enabled);
 const chats=events.filter(item=>['chat','join','leave'].includes(item.kind)).slice(-96);
 const feed=el('socialFeed');
 const chatKey=JSON.stringify(chats.map(item=>[item.id,item.kind,item.name,item.text,item.at]));
 if(chatFingerprint!==chatKey){
 const initial=chatFingerprint===null;chatFingerprint=chatKey;
 if(chats.length===0){
  chatLastId=0;chatPending=0;updateChatCatchUp();
  const empty=document.createElement('p');empty.className='social-empty';
  empty.textContent='La conversación empieza cuando alguien escribe.';
  feed.replaceChildren(empty);
 }else{
  const rows=chats.map(item=>{
   const row=document.createElement('div');row.className='social-message';row.setAttribute('data-chat-id',String(item.id));
   if(item.kind==='join'||item.kind==='leave'){
    row.className='social-activity';
    row.textContent=String(item.name||'Invitado').slice(0,28)+' · '+
     (item.kind==='join'?'ha entrado en la sala':'ha salido de la sala');
    return row;
   }
   const who=document.createElement('div');who.className='social-message-meta';
   const name=String(item.name||'Invitado').trim().slice(0,28)||'Invitado';
   who.textContent=name;
   const avatar=document.createElement('span');avatar.className='social-avatar';
   avatar.setAttribute('aria-hidden','true');avatar.textContent=Array.from(name)[0].toUpperCase();
   who.append(avatar);
   if(Number.isFinite(item.at)&&item.at>0){
    const time=document.createElement('span');time.className='social-time';
    time.textContent=new Date(item.at).toLocaleTimeString('es-ES',{hour:'2-digit',minute:'2-digit'});
    who.append(time);
   }
   const body=document.createElement('div');body.className='social-message-body';
   // Inert plain text, never HTML from participants.
   body.textContent=String(item.text||'').slice(0,240);
   row.append(who,body);return row;
  });
  // Preserve the actual visible message, even when the bounded history drops older rows.
  const previousTop=Number(feed.scrollTop)||0,nearBottom=initial||chatIsNearBottom(feed);
  const frame=feed.getBoundingClientRect?.();
  const oldRows=Array.from(feed.children||[]);
  const surviving=new Set(chats.map(item=>String(item.id)));
  const anchor=!nearBottom&&frame?oldRows.find(row=>surviving.has(row.getAttribute?.('data-chat-id'))&&row.getBoundingClientRect?.().bottom>frame.top+1):null;
  const anchorId=anchor?.getAttribute('data-chat-id'),anchorBefore=anchor?.getBoundingClientRect().top;
  feed.replaceChildren(...rows);
  const nextAnchor=anchorId?rows.find(row=>row.getAttribute('data-chat-id')===anchorId):null;
  const anchorAfter=nextAnchor?.getBoundingClientRect?.().top;
  // Replacing nodes can clamp scrollTop; use its current value for the delta.
  feed.scrollTop=chatScrollTarget({nearBottom,previousTop:nextAnchor?Number(feed.scrollTop)||0:previousTop,height:Number(feed.scrollHeight)||0,clientHeight:Number(feed.clientHeight)||0,anchorBefore,anchorAfter});
  if(nearBottom)chatPending=0;else chatPending=Math.min(99,chatPending+chats.filter(item=>item.kind==='chat'&&item.id>chatLastId).length);
  chatLastId=Math.max(chatLastId,...chats.map(item=>item.id));updateChatCatchUp();
 }
 }
 if(socialRevisionSeen>=0){
  const incoming=events.filter(item=>item.id>socialEventSeen);
  const reaction=incoming.filter(item=>item.kind==='reaction').slice(-1)[0];
  if(reaction){
   cinemaFloatReaction(reaction.text);
   el('socialPulse').textContent=String(reaction.text)+' · '+
     String(reaction.name||'Invitado').slice(0,28);
   if(socialPulseTimer!==null)clearTimeout(socialPulseTimer);
   socialPulseTimer=setTimeout(()=>{el('socialPulse').textContent='';socialPulseTimer=null},3600);
  }
  if(currentScreen!=='party'&&currentScreen!=='companion'){
   const arrivals=incoming.filter(item=>item.kind==='join');
    if(arrivals.length){
     const latest=arrivals[arrivals.length-1];
     el('socialPulse').textContent=String(latest.name||'Invitado').slice(0,28)+' acaba de entrar';
    }
    unreadSocial=Math.min(99,unreadSocial+incoming.filter(item=>item.kind==='chat'||item.kind==='join').length);
   if(unreadSocial>0)el('openParty').textContent='▤ Mi sala · '+unreadSocial+' nuevos';
  }
 }
 socialRevisionSeen=revision;
 socialEventSeen=Math.max(socialEventSeen,0,...events.map(item=>item.id));
}
function markCurrentMoment(){
 const epoch=lastState?.sourceEpoch,source=lastState?.source;
 if(!roomAuthorized||!pageActive||!canMarkMoment(lastState)){
  const message='Los momentos están disponibles durante los vídeos de la sala.';
  el('socialStatus').textContent=message;el('socialPulse').textContent=message;return;
 }
 return sendSocial('moment',String(epoch));
}
if(el('markWatchMoment'))el('markWatchMoment').onclick=markCurrentMoment;
if(el('markPartyMoment'))el('markPartyMoment').onclick=markCurrentMoment;
async function sendSocial(kind,value){
 if(!roomAuthorized||!pageActive){el('socialStatus').textContent='Primero entra con tu PIN.';return;}
 if(socialSending)return;
 const text=String(value||'').trim(),epoch=pageEpoch,draft=el('socialText').value;
 const current=()=>epoch===pageEpoch&&pageActive&&roomAuthorized;
 if(kind==='chat'&&(text.length===0||Array.from(text).length>160))return;
 socialSending=true;
 try{
  // Await the authenticated heartbeat, including an already in-flight one.
  if(!await sendPresence(true))throw Error('No se pudo confirmar tu presencia en la sala. Vuelve a intentarlo.');
  if(!current())return;
  const response=await roomJson('/api/social/'+token,{
   method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',
    'X-Cinema-Control':'1','X-Cinema-Owner':isHost?ownerKey:''},
   body:new URLSearchParams({action:'send',id:presenceId,kind,text}),
   credentials:'same-origin',cache:'no-store'
  });
  if(!current())return;
  if(!response.ok){
   if(response.status===400&&kind==='moment')throw Error('El vídeo cambió o el momento ya no es válido. Vuelve a intentarlo.');
   if(response.status===429)throw Error('Demasiado rápido. Prueba otra vez.');
   if(response.status===403)throw Error('Chat pausado o tu sesión todavía no está lista.');
   throw Error('No se pudo enviar ('+response.status+').');
  }
  await apply(response.data);
  if(!current())return;
  if(kind==='chat'&&el('socialText').value===draft)el('socialText').value='';
  el('socialStatus').textContent=kind==='moment'?'Momento guardado para todos':kind==='chat'?'Mensaje compartido':'Reacción enviada';
  if(kind==='moment')el('socialPulse').textContent='☆ Momento guardado · Mi sala';
 }catch(error){
  if(!current())return;
  const message=String(error.message||error);
  el('socialStatus').textContent=message;
  if(currentScreen==='player')el('socialPulse').textContent=message;
 }
 finally{if(epoch===pageEpoch)socialSending=false}
}
async function moderateSocial(action){
 if(!roomAuthorized||!isHost||!pageActive)return;
 const epoch=pageEpoch,current=()=>epoch===pageEpoch&&pageActive&&roomAuthorized&&isHost;
 try{
  const response=await roomJson('/api/social/'+token,{
   method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',
    'X-Cinema-Control':'1','X-Cinema-Owner':ownerKey},
   body:new URLSearchParams({action}),credentials:'same-origin',cache:'no-store'
  });
  if(!current())return;
  if(!response.ok)throw Error('No autorizado ('+response.status+')');
  await apply(response.data);
  if(!current())return;
  el('socialStatus').textContent=action==='clear'?'Actividad vaciada':
   action==='enable'?'Conversación activada':'Conversación en pausa';
 }catch(error){if(current())el('socialStatus').textContent=String(error.message||error)}
}
const socialReactions={
 reactWatchHeart:'❤️',reactWatchLaugh:'😂',reactWatchClap:'👏',
 reactWatchWow:'😮',reactWatchFire:'🔥',
 reactPartyHeart:'❤️',reactPartyLaugh:'😂',reactPartyClap:'👏',
 reactPartyWow:'😮',reactPartyFire:'🔥'
};
for(const [id,emoji] of Object.entries(socialReactions))
 el(id).onclick=()=>sendSocial('reaction',emoji);
el('socialForm').onsubmit=event=>{
 if(event&&typeof event.preventDefault==='function')event.preventDefault();
 return sendSocial('chat',el('socialText').value);
};
el('socialToggle').onclick=()=>moderateSocial(lastState?.social?.enabled===false?'enable':'disable');
el('socialClear').onclick=async()=>{
 if(!await referenceConfirm('¿Borrar la actividad de esta sesión?','Se eliminarán los mensajes, reacciones y momentos de esta sala.','Borrar'))return;
 return moderateSocial('clear');
};
let lastKickList='';
function renderPeople(shared){
 const people=Array.isArray(shared.participants)?shared.participants:[];
 const fingerprint=JSON.stringify([format,...people.map(p=>[p.id,p.name,p.owner,p.state,p.capabilities])]);
 const roster=el('participants');
 if(cinemaPeopleFingerprint!==fingerprint){
  cinemaPeopleFingerprint=fingerprint;
  if(!people.length)roster.textContent='Esperando participantes…';
  else{
   const rows=people.map(p=>{
    const row=document.createElement('div');row.className='cinema-person';
    const name=String(p.name||'Invitado').trim().slice(0,28)||'Invitado';
    const avatar=document.createElement('span');avatar.className='cinema-person-avatar';
    avatar.setAttribute('aria-hidden','true');avatar.textContent=Array.from(name)[0].toUpperCase();
    const meta=document.createElement('div');meta.className='cinema-person-meta';
    const who=document.createElement('strong');who.textContent=name;
    const state=document.createElement('small');state.textContent=({playing:'Reproduciendo',ready:'Preparado',blocked:'Bloqueado',error:'Error',loading:'Conectando'}[p.state]||'Conectado')+
      (String(p.capabilities||'').startsWith('engine=media3')?' · Media3':format==='dash'&&String(p.capabilities||'').includes('dash=no')?' · sin DASH':format==='mkv'||format==='ts'?' · comprobar códecs':'');
    meta.append(who,state);
    const role=document.createElement('span');role.className='cinema-person-role';role.textContent=p.owner?'Anfitrión':'Invitado';
    row.append(avatar,meta,role);return row;
   });
   roster.replaceChildren(...rows);
  }
 }
 el('cinemaInviteMore').hidden=!isHost||!roomAuthorized||!/^\d{6}$/.test(joinPin||'');
 setTextIfChanged(el('roomRole'),isHost?'Eres el anfitrión · acceso privado':
  'Eres invitado · controles '+(shared.guestControls?'permitidos':'del anfitrión'));
 el('ownerTools').hidden=!isHost;
 const kickTools=el('kickGuestTools');
 kickTools.hidden=!isHost||!people.some(p=>!p.owner);
 if(isHost){
  const guests=people.filter(p=>!p.owner&&/^[a-zA-Z0-9_-]{12,64}$/.test(p.id||''));
  const kickList=JSON.stringify(guests.map(p=>[p.id,p.name]));
  if(kickList!==lastKickList){
   lastKickList=kickList;
   kickTools.replaceChildren(...guests.map(p=>{
     const button=document.createElement('button');
     button.type='button';button.className='btn btn-quiet';
     button.textContent='Expulsar · '+String(p.name||'Invitado');
     button.setAttribute('aria-label','Expulsar a '+String(p.name||'Invitado'));
     button.onclick=()=>kickGuest(p.id,p.name);
     return button;
   }));
  }
  const allow=shared.guestControls===true;
  setTextIfChanged(el('controlModeLabel'),allow?'Los invitados pueden controlar la reproducción':
   'Solo el anfitrión puede controlar la reproducción');
  setTextIfChanged(el('toggleGuestControls'),allow?'Restringir al anfitrión':'Permitir controles invitados');
 }
 const can=roomControlsAllowed();
 for(const id of ['pause','back','forward','jumpStep']){
  el(id).disabled=!can;
 }
 const duration=durationNow();
 el('seek').disabled=!can||!mediaReady||!Number.isFinite(duration)||duration<=0;
 // Keep Play actionable for authenticated guests. When the room is paused
 // and permission is reserved, a tap explains how to ask the owner instead.
 el('play').disabled=!roomAuthorized;
 if(!can&&!shared.playing&&!shared.ended){
  el('play').textContent='▶ Cómo reproducir';
  el('play').title='El anfitrión debe iniciar la sala o permitir controles';
 }else{
  el('play').title='';
 }
}
async function kickGuest(client,name){
 if(!roomAuthorized||!isHost)return;
 if(!await referenceConfirm('¿Expulsar a '+String(name||'este invitado')+'?',
   'Se cerrará su sesión actual y se bloqueará su dirección LAN 10 minutos.','Expulsar'))return;
 try{
  const response=await fetch('/api/kick/'+token,{
   method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',
    'X-Cinema-Control':'1','X-Cinema-Owner':ownerKey},
   body:new URLSearchParams({id:client}),credentials:'same-origin',cache:'no-store'
  });
  if(!response.ok)throw Error('HTTP '+response.status);
  await apply(await response.json(),true);
  show('Invitado expulsado; la sesión y sus retransmisiones LIVE han sido revocadas.');
 }catch(e){show('No se pudo expulsar: '+String(e.message||e),true)}
}
// @room-policy accessMessage (generated; edit web/room/policy.cjs)
function accessMessage(status){
 if(status===400||status===403)return 'Comprueba el código de la sala. Si has hecho varios intentos, espera un momento.';
 if(status===404||status===410)return 'Esta sala ya no está disponible. Pide una nueva invitación.';
 if(status===429)return 'Demasiados intentos. Espera un momento antes de volver a entrar.';
 return 'No se pudo contactar con el anfitrión. Comprueba tu conexión e inténtalo de nuevo.';
}
function setAccessGate(open,focus=false){
 const gate=el('accessGate'),app=el('authorizedRoom');
 if(open){
  gate.hidden=false;
  app.inert=true;
  if(focus)el('pinInput').focus?.({preventScroll:true});
 }else{
  app.inert=false;
  gate.hidden=true;
  if(focus){
   const selected=el(czTabButtons[currentScreen==='companion'?'party':currentScreen]||czTabButtons.player);
   selected?.focus?.({preventScroll:true});
  }
 }
}
// Older TV WebViews without inert still cannot Tab out of the PIN dialog.
el('accessGate').addEventListener('keydown',event=>{
 if(event.key!=='Tab'||el('accessGate').hidden)return;
 const available=[el('pinInput'),el('enterRoom')].filter(node=>!node.disabled);
 if(!available.length){event.preventDefault();return;}
 const index=available.indexOf(document.activeElement);
 event.preventDefault();
 available[(index<0?(event.shiftKey?available.length-1:0):(index+(event.shiftKey?-1:1)+available.length)%available.length)].focus?.();
});
function setAccessBusy(busy){
 const button=el('enterRoom'),input=el('pinInput');
 button.disabled=busy;input.disabled=busy;
 button.setAttribute('aria-busy',String(busy));
 setTextIfChanged(button,busy?'Entrando…':'Entrar en la sala');
}
async function enterPrivateRoom(code){
 if(!pageActive||joinAttemptInProgress)return;
 const epoch=pageEpoch;
 if(!/^[0-9]{6}$/.test(code||'')){
  setAccessGate(true);
  el('pinMessage').textContent='Introduce los 6 números que facilita el anfitrión.';
  el('pinInput').setAttribute('aria-invalid','true');el('pinInput').focus?.();
  return;
 }
 joinAttemptInProgress=true;
 setAccessBusy(true);el('pinInput').setAttribute('aria-invalid','false');
 el('pinMessage').textContent='Conectando con tu sala…';
 try{
  const response=await roomJson('/api/join/'+token,{
   method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',
    'X-Cinema-Control':'1','X-Cinema-Owner':ownerKey||''},
   body:new URLSearchParams({code}),credentials:'same-origin',cache:'no-store'
  });
  if(epoch!==pageEpoch)return;
  if(!response.ok){const failure=Error(accessMessage(response.status));failure.status=response.status;throw failure;}
  const data=response.data;
  if(data.joined!==true)throw Error('El acceso no se ha autorizado');
  roomAuthorized=true;isHost=data.owner===true;
  joinPin=code;remember('cz_pin_'+token,code);
  setAccessGate(false,true);
  if(!playerInitialized&&currentScreen!=='companion'){playerInitialized=true;initialize();}
  openRealtime();
  poll(true);
  refreshLiveStatus(); // Do not make a newly joined guest hunt for the LIVE tab.
  sendPresence(true);
 }catch(error){
  if(epoch!==pageEpoch)return;
  roomAuthorized=false;isHost=false;compassConfirmedAt=null;
  setAccessGate(true);
  el('pinMessage').textContent=accessMessage(error.status);
  if(error.status===400||error.status===403)el('pinInput').setAttribute('aria-invalid','true');
 }finally{if(epoch===pageEpoch){joinAttemptInProgress=false;setAccessBusy(false);if(!roomAuthorized)setAccessGate(true,true)}}
}
el('enterRoom').onclick=()=>enterPrivateRoom(String(el('pinInput').value||'').trim());
el('pinInput').onkeydown=event=>{if(event.key==='Enter'&&!event.isComposing){event.preventDefault();el('enterRoom').onclick()}};
el('pinInput').oninput=()=>el('pinInput').setAttribute('aria-invalid','false');
el('renameGuest').onclick=()=>{
 const result=window.prompt?window.prompt('Nombre visible en la sala (máximo 28 caracteres)',displayName):null;
 if(result===null)return;
 const sanitized=result.trim().replace(/[\u0000-\u001f]/g,'').slice(0,28);
 if(!sanitized)return;
 displayName=sanitized;remember('cz_name_'+token,displayName);
  rememberNickname(displayName);sendPresence(true);
};
el('toggleGuestControls').onclick=async()=>{
 if(!isHost)return;
 const desired=!(lastState&&lastState.guestControls===true);
 try{
  const res=await fetch('/api/permissions/'+token,{
   method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',
    'X-Cinema-Control':'1','X-Cinema-Owner':ownerKey},
   body:new URLSearchParams({allow:desired?'true':'false'}),
   credentials:'same-origin',cache:'no-store'
  });
  if(!res.ok)throw Error('Permisos denegados');
  await apply(await res.json(),true);
 }catch(error){show('No se pudieron cambiar los permisos: '+error.message,true)}
};





/**
 * Real server push over authenticated WebSocket (read-only).
 * HTTP polling stays alive as a fallback and for session refresh.
 */
function openRealtime(){
 if(!roomAuthorized||!pageActive||realtime||typeof window.WebSocket!=='function')return;
 const host=window.location.host;
 if(!host)return;
 let socket;
 try{socket=new window.WebSocket('ws://'+host+'/ws/'+token);}
 catch(error){return;}
 realtime=socket;
 socket.onopen=()=>{
  if(realtime!==socket)return;
  realtimeOnline=true;realtimeRetry=0;lastRealtimeAt=Date.now();
  el('queueConnection').textContent='● Tiempo real';
  el('queueConnection').className='queue-connection live';
  connection.textContent='TIEMPO REAL';connection.className='connection online';
 };
 socket.onmessage=event=>{
  if(realtime!==socket||typeof event.data!=='string')return;
  if(event.data.startsWith('pong:')){
   const sent=Number(event.data.slice(5));
   const rtt=performance.now()-sent;
   if(Number.isFinite(rtt)&&rtt>=0&&rtt<5000){
    measuredHalfRttMs=measuredHalfRttMs?measuredHalfRttMs*.75+rtt*.125:rtt/2;
    latencyPolicy=adaptiveLatencyStep(latencyPolicy,rtt);
    el('latency').textContent=Math.round(rtt)+' ms · WebSocket';
   }
   return;
  }
  let message;
  try{message=JSON.parse(event.data)}catch(e){return}
  if(!message||message.kind!=='state'||!message.state)return;
  lastRealtimeAt=Date.now();
  connection.textContent='TIEMPO REAL';connection.className='connection online';
  apply(message.state,false);
 };
 socket.onclose=()=>{
  if(realtime!==socket)return;
  realtime=null;realtimeOnline=false;
  el('queueConnection').textContent='HTTP de respaldo';
  el('queueConnection').className='queue-connection';
  if(!roomAuthorized)return;
  const delay=Math.min(15000,700*Math.pow(2,Math.min(realtimeRetry++,5)))*(0.85+Math.random()*.15);
  if(reconnectTimer!==null)clearTimeout(reconnectTimer);
  reconnectTimer=setTimeout(()=>{reconnectTimer=null;openRealtime();},delay);
 };
 socket.onerror=()=>{try{socket.close()}catch(e){}};
}


/** Custom destructive confirmation; legacy browsers without HTMLDialogElement retain safe confirmation. */
