
'use strict';
const token='__ROOM_TOKEN__';
let format='__ROOM_FORMAT__',youtubeId='__YOUTUBE_ID__';
let isYouTube=format==='youtube';
// Source ID is embedded atomically with its format in the HTML response.
let activeSourceId=Number('__SOURCE_ID__'),activeSourceEpoch=Number('__SOURCE_EPOCH__'),sourceGeneration=0,lastQueueFingerprint='';
function sourceQuery(){return '?source='+String(activeSourceId||'initial')+(Number.isSafeInteger(activeSourceEpoch)&&activeSourceEpoch>0?'&epoch='+activeSourceEpoch:'');}
const el=id=>document.getElementById(id);
function setTextIfChanged(node,text){
 if(node.textContent!==text)node.textContent=text;
}
 // Tabs only change visibility. All media/signaling remains mounted.
 const czScreens={
  player:['stage','watchShortcuts','imperialStatusPanel','imperialIntroduction'],party:['socialSection','queueSection','roomPeople'],
  companion:['companionIntro','socialSection','queueSection','roomPeople'],
  live:['liveStandby','liveSection'],
  info:['infoDashboard','infoBack','statsSection','diagPanel','diagLauncher','infoDetails']
 };
 const czTabButtons={player:'czTabPlayer',party:'czTabParty',
  live:'czTabLive',info:'czTabInfo'};
 let currentScreen='player';
 function cinemaScreen(screen){
  // Saved tabs from earlier builds are mapped into the new combined area.
  if(screen==='queue'||screen==='people')screen='party';
  if(!Object.prototype.hasOwnProperty.call(czScreens,screen))screen='player';
  if(document.body.classList.contains('cinema-social-open'))cinemaCloseSocial(false);
  if(screen==='info'&&currentScreen!=='info')showInfoCategory(null);
  if(screen!=='player'&&focusActive)exitCinema();
  const previous=currentScreen;
  const showIds=new Set(czScreens[screen]);
  for(const id of new Set(Object.values(czScreens).flat()))
   el(id).classList.toggle('cz-not-current',!showIds.has(id));
  for(const [name,id] of Object.entries(czTabButtons)){
   const button=el(id),active=name===screen||(name==='party'&&screen==='companion');
   button.classList.toggle('is-active',active);
   button.setAttribute('aria-selected',active?'true':'false');
   button.tabIndex=active?0:-1;
  }
  currentScreen=screen;
  document.body.classList.remove('cinema-social-open');
  el('roomMain').classList.toggle('companion-open',screen==='companion');
  el('roomMain').classList.toggle('pro-player',screen==='player');
  if(screen==='companion'){
   ++sourceGeneration;
   // A tablet is a sidecar. It must not duplicate the TV picture or sound.
   joined=false;localVerified=false;primePending=false;
   if(typeof pausedLocal==='function')try{pausedLocal()}catch(e){}
   if(hls){try{hls.destroy()}catch(e){}hls=null}
   if(dash){try{dash.reset()}catch(e){}dash=null}
   if(yt&&typeof yt.destroy==='function'){try{yt.destroy()}catch(e){}yt=null}
   if(video&&typeof video.removeAttribute==='function')video.removeAttribute('src');
   if(video&&typeof video.load==='function')try{video.load()}catch(e){}
   playerInitialized=false;mediaReady=false;
   if(lastState)renderCompanion(lastState);
  }else if(previous==='companion'&&roomAuthorized&&!playerInitialized){
   playerInitialized=true;initialize();poll(true);
  }
  if(screen==='party'||screen==='companion'){
   unreadSocial=0;el('openParty').textContent='▤ Mi sala';
  }
  try{window.sessionStorage?.setItem('cz_view_'+token,screen)}catch(e){}
  if(window.scrollTo)window.scrollTo({top:0,behavior:'instant'});
 }
 for(const name of Object.keys(czTabButtons))
  el(czTabButtons[name]).onclick=()=>cinemaScreen(name);
 // WAI-ARIA tablist keyboard navigation: preserve single Tab stop and
 // provide an explicit path through every destination outside TV mode.
 el('czNav').addEventListener('keydown',event=>{
  const names=Object.keys(czTabButtons),index=names.findIndex(name=>el(czTabButtons[name])===event.target);
  if(index<0||event.altKey||event.ctrlKey||event.metaKey)return;
  let next;
  if(event.key==='ArrowRight')next=(index+1)%names.length;
  else if(event.key==='ArrowLeft')next=(index+names.length-1)%names.length;
  else if(event.key==='Home')next=0;
  else if(event.key==='End')next=names.length-1;
  else return;
  event.preventDefault();event.stopPropagation();
  cinemaScreen(names[next]);el(czTabButtons[names[next]]).focus({preventScroll:true});
 });

 el('openParty').onclick=()=>cinemaOpenSocial('chat');
 el('openDirect').onclick=()=>cinemaScreen('live');
 el('companionWatchHere').onclick=()=>cinemaScreen('player');
 const sideTabs={chat:'sideChat',people:'sidePeople',moments:'sideMoments',queue:'sideQueue'};
 for(const [pane,id] of Object.entries(sideTabs)){
  el(id).onclick=()=>{
   el('roomSide').setAttribute('data-pane',pane);
   if(pane==='moments')el('cinemaMoments').open=true;
   if(pane==='chat'){unreadSocial=0;el('openParty').textContent='▤ Mi sala';}
   for(const [name,button] of Object.entries(sideTabs))
    el(button).setAttribute('aria-pressed',String(name===pane));
  };
 }
 el('companionPlay').onclick=()=>{
  if(!lastState)return;
  const action=lastState.ended?'replay':lastState.playing?'pause':'play';
  command(action,lastState.ended?0:lastState.position);
 };
 el('companionBack').onclick=()=>{if(lastState)command('seek',Math.max(0,lastState.position-10))};
 el('companionForward').onclick=()=>{if(lastState)command('seek',lastState.position+10)};
 /** One focused option panel. Reuses the same technical views and their listeners. */
 function showInfoCategory(category){
  const groups={quality:['statsSection'],diagnostics:['diagLauncher','diagPanel'],
   help:['infoDetails']};
  el('infoDashboard').hidden=category!==null;
  el('infoBack').hidden=category===null;
  for(const [name,ids] of Object.entries(groups))
   for(const id of ids)
    el(id).classList.toggle('cz-detail-hidden',category!==name);
  if(window.scrollTo)window.scrollTo({top:0,behavior:'instant'});
 }
 el('infoQuality').onclick=()=>showInfoCategory('quality');
 el('infoDiagnostics').onclick=()=>{
  showInfoCategory('diagnostics');
  if(el('diagPanel').hidden&&typeof el('diagToggle').onclick==='function')
   el('diagToggle').onclick();
 };
 el('infoHelp').onclick=()=>showInfoCategory('help');
 el('infoTV').onclick=()=>{
  if(typeof el('tvModeToggle').onclick==='function')el('tvModeToggle').onclick();
  showInfoCategory(null);
 };
 el('infoBackButton').onclick=()=>showInfoCategory(null);
 showInfoCategory(null);

const stage=el('stage'),screen=el('screen'),video=el('movie'),seek=el('seek');
const overlay=el('overlay'),quality=el('quality'),ytHolder=el('youtubeHolder');
const connection=el('connection'),status=el('status'),statusText=el('statusText');
let joined=false,dragging=false,lastRevision=-1,polling=false,lastState=null,hls=null,dash=null,yt=null;
let seekGesture=null;
let acceptedStateGeneration=0,acceptedStateSequence=0;
function acceptRoomOrder(shared){
 const g=shared.stateGeneration,q=shared.stateSequence;
 if(!Number.isSafeInteger(g)||!Number.isSafeInteger(q)||g<1||q<1)return acceptedStateGeneration===0;
 if(g<acceptedStateGeneration||(g===acceptedStateGeneration&&q<=acceptedStateSequence))return false;
 if(g>acceptedStateGeneration&&acceptedStateGeneration!==0){
  compassConfirmedAt=null;compassCheckedSource=null;compassReloadedSource=null;
  lastRevision=-1;socialRevisionSeen=-1;socialEventSeen=0;unreadSocial=0;
  chatFingerprint=null;chatLastId=0;chatPending=0;
  localEnded=false;localEndRevision=-1;endReportedRevision=-1;
 }
 acceptedStateGeneration=g;acceptedStateSequence=q;return true;
}
let mediaReady=false,mediaError=null,playingAt=0,muted=false,lastPlayCommandAt=0;
let focusActive=false,localSeekingAt=0;
let cinemaHideTimer=null,controlsPinned=false,controlsLocked=false,nativeFullscreenSeen=false;
let localVerified=false,localBlocked=false,primePending=false,lastPresenceAt=0;
let presenceBusy=false,presencePending=false,pageActive=true,pageEpoch=0;
let presenceFlight=null,playAttempt=0;
const pageRequests=new Set();
let activationAttemptAt=0;
let localEnded=false, endReportedRevision=-1, localEndRevision=-1;
let skipStep=10;
const fragments=new URLSearchParams((window.location.hash||'').replace(/^#/,''));
function saved(key){try{return window.sessionStorage?.getItem(key)||''}catch(e){return ''}}
function remember(key,value){try{window.sessionStorage?.setItem(key,value)}catch(e){}}
// Only a chosen nickname is kept between rooms; NEVER persist PINs or owner secrets.
function savedNickname(){try{return (window.localStorage?.getItem('cz_nickname')||'').trim().replace(/[\u0000-\u001f\u007f-\u009f\u202a-\u202e]/gi,'').slice(0,28)}catch(e){return ''}}
function rememberNickname(value){try{window.localStorage?.setItem('cz_nickname',value)}catch(e){}}
let joinPin=fragments.get('pin')||saved('cz_pin_'+token);
let ownerKey=fragments.get('owner')||saved('cz_owner_'+token);
if(fragments.get('pin'))remember('cz_pin_'+token,joinPin);
if(fragments.get('owner'))remember('cz_owner_'+token,ownerKey);
if(window.history&&window.history.replaceState&&window.location.pathname){
 try{window.history.replaceState(null,'',window.location.pathname)}catch(e){}
}
const existingId=saved('cz_client_'+token);
const presenceId=/^[a-zA-Z0-9_-]{12,64}$/.test(existingId)?existingId:
 'cz'+Date.now().toString(36)+Math.random().toString(36).slice(2,16);
remember('cz_client_'+token,presenceId);
let displayName=saved('cz_name_'+token)||savedNickname()||'Invitado';
let roomAuthorized=false,isHost=false,playerInitialized=false,joinAttemptInProgress=false;
let realtime=null,realtimeOnline=false,lastRealtimeAt=0,realtimeRetry=0;
let measuredHalfRttMs=0,lastTransportPing=0,reconnectTimer=null;
