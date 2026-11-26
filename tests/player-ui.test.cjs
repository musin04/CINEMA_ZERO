'use strict';
const fs = require('node:fs');
const vm = require('node:vm');
const assert = require('node:assert/strict');
const html = fs.readFileSync('app/src/main/assets/watch.html', 'utf8');
const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)];
assert.equal(scripts.length,1,'one inline controller');
const ids = [...html.matchAll(/\bid="([^"]+)"/g)].map(x=>x[1]);
assert.equal(ids.length,new Set(ids).size,'unique DOM ids');
for (const id of ['stage','youtubeHolder','youtubePlayer','closeTheater','full','sound','play','pause','seek','status','sync','jumpStep','controlReveal','railCaption','dockPin','dockLock','fitMode','theaterExit','cinemaDock','activateCard','activateNow','activateTitle','activateHint','peers','accessGate','pinInput','enterRoom','pinMessage','participants','roomRole','ownerTools','toggleGuestControls','renameGuest','queueItems','queueHost','queueMeta','queueConnection','queueUrl','queueTitle','queueNext','queuePrevious','queueAdd','queueAuto','diagPanel','diagGrid','diagIssues','kickGuestTools','diagToggle','diagClose','liveSection','liveVideo','liveFrame','liveJoin','liveLeave','liveInfo','liveState','liveFullscreen','liveLandscape','liveRotate','liveFit','livePip','liveRetry','livePictureInfo','tvModeToggle','socialSection','socialFeed','socialForm','socialText',
 'socialSend','socialLiveChip','socialStatus','socialModeration','socialToggle','socialClear',
 'socialPulse','reactWatchHeart','reactWatchLaugh','reactWatchClap','reactWatchWow',
 'reactWatchFire','reactPartyHeart','reactPartyLaugh','reactPartyClap','reactPartyWow',
 'reactPartyFire']){
 assert(ids.includes(id),'missing control '+id);
}
for(const text of ['body.theater-open .stage','.stage:fullscreen','playerVars:{playsinline:1,controls:0,fs:0,disablekb:1','lastState&&lastState.playing','height:100dvh!important','cinemaScheduleHide()','controlsLocked']){
 assert(html.includes(text),'missing cinema integration '+text);
}
assert(html.includes('strict-origin-when-cross-origin'),'YouTube Referer identity preserved');

assert(html.includes('grid-area:picture!important;align-self:end'),'native media controls overlay picture');
assert(html.includes(':not(:has(.youtube-mode))'),'YouTube iframe remains unobstructed');
assert(html.includes('min-width:44px!important'),'player controls retain accessible target size');
assert(html.includes('grid-template-areas:"head" "picture" "dock" "status"'),'compact layout keeps controls inside player frame without obscuring video');
assert(html.includes('function updateCinemaTransport()'),'transport visibility follows actual playback');
assert(html.includes('function paintCinemaProgress(position,duration)'),'timeline fill follows media position');
for(const id of ['cinemaSettingsSheet','cinemaCenterPlay','cinemaCenterBack','cinemaCenterForward','cinemaSocialSheet','cinemaPeople','cinemaChat','cinemaSideClose','cinemaInviteMore','cinemaVolume','cinemaBrightness','cinemaSubtitles']){
 assert(ids.includes(id),'missing real Imperial control '+id);
}
assert(html.includes("if(roomControlsAllowed()&&!liveNow()&&mediaReady)"),'seek gestures obey owner permissions');
assert(html.includes("dialog.appendChild(panel)")&&html.includes("anchor.parentNode.insertBefore(panel,anchor.nextSibling)"),'social sheet preserves original live DOM');
assert(html.includes("cinemaDriftMs=delta*1000"),'sync measurement is real');


function makeMock(format, options={}) {
 const elements = new Map();
 const listeners = {}, windowListeners={};
 function element(id){
  if(elements.has(id))return elements.get(id);
  const classes=new Set();
  const el={id,hidden:['diagPanel','liveSection','liveVideo','liveFrame','liveLeave'].includes(id),textContent:'',value:'',className:'',disabled:false,children:[],
   style:{setProperty(key,value){this[key]=value}},
    classList:{add(x){classes.add(x)},remove(x){classes.delete(x)},contains(x){return classes.has(x)},toggle(x,v){if(v)classes.add(x);else classes.delete(x)}},
   setAttribute(name,value){this[name]=value},getAttribute(name){return this[name]},
   replaceChildren(...children){this.children=children},append(...children){(this.children||=[]).push(...children)},
   add(x){(this.children||=[]).push(x)},
   appendChild(node){node.parentNode=this;return node},
   insertBefore(node){node.parentNode=this;return node},
   play(){this.paused=false;return Promise.resolve()},pause(){this.paused=true},
   canPlayType(){return 'maybe'},paused:true,currentTime:0,duration:120,
   requestFullscreen(){this.calledNative=true;return Promise.resolve()},
   focus(){document.activeElement=this},scrollIntoView(){this.scrolled=true},
   getClientRects(){return this.hidden?[]:[this.getBoundingClientRect()]},
   getBoundingClientRect(){const order=['tvModeToggle','play','pause','sync','full'];
    const index=Math.max(0,order.indexOf(id));
    return {left:20+index*130,right:130+index*130,top:100,bottom:160};}
  };
  elements.set(id,el);return el;
 }
 let shared={playing:true,ended:false,position:42,revision:1,guestControls:false,participants:[]};
 if(options.queue)shared={
  ...shared,revision:5,position:10,queueRevision:1,sourceEpoch:1,autoNext:true,
  queueIndex:options.staleStart?1:0,
  source:options.staleStart?{id:12,title:'Segundo vídeo activo',format:'mp4',youtubeId:''}:
   {id:11,title:'Primer vídeo',format:'mp4',youtubeId:''},
  queue:[
   {id:11,title:'Primer vídeo',format:'mp4',current:true},
   {id:12,title:'Siguiente YouTube',format:'youtube',current:false}
  ]
 };
 if(options.social)shared.social={enabled:true,revision:0,events:[]};
 let posts=[],presence=[],loginCalls=[],permissionChanges=[],queueActions=[],socialActions=[],kickActions=[],displayActions=[],sockets=[],ytOptions=null,
  ytState=2,ytPosition=0,ytMuted=false,shouldBlock=false,seekCalls=0;
 let timeoutCalls=[],nextTimeoutId=0,intervalCallbacks=[],rtcPeers=[],livePosts=[];
 let pendingOfferResolves=[],activeLiveSession='projection-first';
 const mockYT={Player:function(id,options){
   ytOptions=options;
   const yt={getCurrentTime(){return ytPosition},getDuration(){return 120},
    getPlayerState(){return ytState},seekTo(n){ytPosition=n;seekCalls++},
    getIframe(){return {setAttribute(){}}},
    playVideo(){
      if(shouldBlock){options.events.onAutoplayBlocked();return}
      ytState=1;options.events.onStateChange({data:1});
    },
    pauseVideo(){ytState=2;options.events.onStateChange({data:2})},
    mute(){ytMuted=true},unMute(){ytMuted=false},destroy(){ytState=2}};
   options.events.onReady();
   return yt;
 }};
 const document={getElementById:element,
  querySelectorAll(){return ['tvModeToggle','play','pause','sync','full'].map(element)},
  createElement(tag){return {tag,src:'',onload:null,onerror:null,children:[],className:'',
   textContent:'',disabled:false,setAttribute(name,value){this[name]=value},
   append(...children){this.children.push(...children)},
   replaceChildren(...children){this.children=children}
  }},
  head:{appendChild(node){
   if(node.src==='https://www.youtube.com/iframe_api')setImmediate(()=>context.window.onYouTubeIframeAPIReady());
  }},
  body:{classList:element('body').classList},
  addEventListener(name,fn){listeners[name]=fn},
  activeElement:{tagName:'BODY'},fullscreenEnabled:false,fullscreenElement:null,
  exitFullscreen(){this.fullscreenElement=null;return Promise.resolve()}
 };
 const saved=options.sessionData||new Map();
 const nativeViewport=[];
 const window={
  CinemaLiveViewport:{fullscreen(enabled){nativeViewport.push(enabled)}},
  location:{origin:'http://192.168.43.1:8765',host:'192.168.43.1:8765',pathname:'/room/testroom',
   hash:options.noPin?'':(options.owner===false?'#pin=123456':'#pin=123456&owner=secretowner')+
     (options.companion?'&view=companion':'')},
  sessionStorage:{getItem(k){return saved.get(k)||null},setItem(k,v){saved.set(k,v)}},
  history:{replaceState(){}},prompt(){return 'Invitado de prueba'},confirm(){return options.confirm!==false},
  isSecureContext:false,addEventListener(name,fn){windowListeners[name]=fn},document,YT:mockYT
 };
 if(options.websocket){
  window.WebSocket=class{
   constructor(url){this.url=url;this.readyState=0;this.sent=[];sockets.push(this)}
   open(){this.readyState=1;if(this.onopen)this.onopen()}
   send(value){this.sent.push(value)}
   state(value){if(this.onmessage)this.onmessage({data:JSON.stringify({kind:'state',state:value})})}
   close(){this.readyState=3;if(this.onclose)this.onclose()}
  };
 }
 if(options.liveWebRTC){
  window.RTCPeerConnection=class{
   constructor(config){this.config=config;this.connectionState='connecting';this.transceivers=[];
    this.remoteDescription=null;this.localDescription=null;this.ice=[];rtcPeers.push(this)}
   addTransceiver(kind,opts){this.transceivers.push({kind,direction:opts.direction})}
   async createOffer(){return {type:'offer',sdp:'v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96'}}
   async setLocalDescription(offer){
    this.localDescription=offer;
    if(this.onicecandidate)this.onicecandidate({candidate:{
     candidate:'candidate:1 1 UDP 123 192.168.1.15 5500 typ host',sdpMid:'0',sdpMLineIndex:0}});
   }
   async setRemoteDescription(answer){this.remoteDescription=answer}
   async addIceCandidate(ice){this.ice.push(ice)}
   async getStats(){return new Map([['v',{type:'inbound-rtp',kind:'video',ssrc:42,
    framesPerSecond:24,packetsLost:0,jitter:0.01,bytesReceived:40000,timestamp:1600}]])}
   close(){this.connectionState='closed'}
  };
 }
 const fetch=async(url,request)=>{
  if(String(url).includes('/api/live/')){
   if(options.liveStatusUnavailable&&!String(url).includes('?')&&request?.method!=='POST')
    return {ok:false,status:503};
   if(options.liveWebRTC&&request&&request.method==='POST'){
    const payload=Object.fromEntries(request.body.entries());
    livePosts.push(payload);
    if(options.delayLiveOffers&&payload.action==='offer')
     await new Promise(resolve=>pendingOfferResolves.push(resolve));
    return {ok:true,async json(){return {ok:true}}};
   }
   if(options.liveWebRTC&&String(url).includes('op=poll'))return {ok:true,async json(){
    return {active:true,connected:true,answer:Buffer.from('v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96').toString('base64'),
     candidates:[{mid:'0',line:0,data:Buffer.from('candidate:host').toString('base64')}]}
   }};
   if(options.live&&String(url).includes('op=poll'))return {ok:true,async json(){return {active:true,answer:'',candidates:[]}}};
   if(options.live)return {ok:true,async json(){return {active:true,session:activeLiveSession,width:1280,height:720,fps:24,bitrate:1800000,audio:'off',viewers:1,maxViewers:4}}};
   return {ok:true,async json(){return {active:false}}};
  }
  if(String(url).includes('/api/join/')){
   loginCalls.push(Object.fromEntries(request.body.entries()));
   if(options.rejectPin)return {ok:false,status:403};
   return {ok:true,async json(){return {joined:true,owner:options.owner!==false}}};
  }
  if(String(url).includes('/api/queue/')){
   const payload=Object.fromEntries(request.body.entries());queueActions.push(payload);
   if(options.queue){
    const oldId=shared.source.id;
    if(payload.action==='next'&&shared.queueIndex<shared.queue.length-1)shared.queueIndex++;
    if(payload.action==='previous'&&shared.queueIndex>0)shared.queueIndex--;
    if(payload.action==='auto-off')shared.autoNext=false;
    if(payload.action==='auto-on')shared.autoNext=true;
    if(payload.action==='add')shared.queue.push({
     id:100+queueActions.length,title:payload.title||'Nuevo vídeo',
     format:'mp4',current:false
    });
    if(payload.action==='remove'&&shared.queue.length>1){
     const removed=shared.queue.findIndex(t=>String(t.id)===payload.id);
     if(removed>=0)shared.queue.splice(removed,1);
     shared.queueIndex=Math.min(shared.queueIndex,shared.queue.length-1);
    }
    if(payload.action==='up'||payload.action==='down'){
     const from=shared.queue.findIndex(t=>String(t.id)===payload.id);
     const to=from+(payload.action==='up'?-1:1);
     if(from>=0&&to>=0&&to<shared.queue.length){
      const now=shared.queue[shared.queueIndex].id;
      const [item]=shared.queue.splice(from,1);shared.queue.splice(to,0,item);
      shared.queueIndex=shared.queue.findIndex(t=>t.id===now);
     }
    }
    const current=shared.queue[shared.queueIndex];
    shared.queue.forEach(t=>t.current=t===current);
    if(current.id!==oldId){
     shared.source={id:current.id,title:current.title,format:current.format,
      youtubeId:current.format==='youtube'?'M7lc1UVf-VE':''};
     shared.sourceEpoch++;shared.position=0;shared.playing=true;shared.ended=false;
    }
    shared.queueRevision++;shared.revision++;
   }
   return {ok:true,async json(){return {...shared}}};
  }
  if(String(url).includes('/api/social/')){
   const payload=Object.fromEntries(request.body.entries());
   socialActions.push(payload);
   if(!shared.social)return {ok:false,status:404};
   if(payload.action==='send'){
    if(shared.social.enabled===false)return {ok:false,status:403};
    shared.social.events.push({id:shared.social.events.length+1,at:Date.now(),
     kind:payload.kind,name:options.owner===false?'Invitado':'Anfitrión',text:payload.text});
   }else if(payload.action==='clear')shared.social.events=[];
   else if(payload.action==='enable')shared.social.enabled=true;
   else if(payload.action==='disable')shared.social.enabled=false;
   shared.social.revision++;
   shared.socialRevision=shared.social.revision;
   return {ok:true,async json(){return {...shared,social:{...shared.social}}}};
  }
  if(String(url).includes('/api/kick/')){
   kickActions.push(Object.fromEntries(request.body.entries()));
   shared.participants=shared.participants.filter(p=>p.id!==kickActions[kickActions.length-1].id);
   shared.revision++;
   return {ok:true,async json(){return {...shared}}};
  }
  if(String(url).includes('/api/display/')){
   assert.equal(request.headers['X-Cinema-Owner'],'secretowner','owner token required for TV selection');
   const payload=Object.fromEntries(request.body.entries());displayActions.push(payload);
   shared={...shared,revision:shared.revision+1,primaryDisplayId:payload.id};
   return {ok:true,async json(){return {...shared}}};
  }
  if(String(url).includes('/api/permissions/')){
   const payload=Object.fromEntries(request.body.entries());
   permissionChanges.push(payload);
   shared.guestControls=payload.allow==='true';
   return {ok:true,async json(){return {...shared}}};
  }
  if(String(url).includes('/api/state/'))return {ok:true,async json(){return {...shared}}};
  if(String(url).includes('/api/presence/')){
   presence.push(Object.fromEntries(request.body.entries()));
   return {ok:true,async json(){return {...shared}}};
  }
  if(String(url).includes('/api/control/')){
   const payload=Object.fromEntries(request.body.entries());posts.push(payload);
   if(payload.action==='end'){
    if(Number(payload.revision)===shared.revision&&!shared.ended){
     shared.playing=false;shared.ended=true;shared.position=Number(payload.time);
     shared.revision++;
    }
   }else if(payload.action==='replay'){
    shared.playing=true;shared.ended=false;shared.position=0;shared.revision++;
   }else{
    if(payload.action==='play'&&!shared.ended)shared.playing=true;
    if(payload.action==='pause')shared.playing=false;
    if(payload.action==='seek'){shared.position=Number(payload.time);shared.ended=false}
    shared.revision++;
   }
   return {ok:true,async json(){return {...shared}}};
  }
  throw Error('unexpected fetch: '+url);
 };
 const context={
  document,window,fetch,Option:class{constructor(label,value){this.label=label;this.value=value}},
  setInterval(fn){intervalCallbacks.push(fn);return intervalCallbacks.length},
  clearInterval(id){if(id>=1&&id<=intervalCallbacks.length)intervalCallbacks[id-1]=()=>{}},
  setTimeout(fn,delay=0){const id=++nextTimeoutId;timeoutCalls.push({id,fn,delay});return id},
  clearTimeout(id){timeoutCalls=timeoutCalls.filter(timer=>timer.id!==id)},
  performance:{now(){return 15}},URLSearchParams,console,
  btoa:s=>Buffer.from(s,'binary').toString('base64'),atob:s=>Buffer.from(s,'base64').toString('binary'),
 };
 const script=scripts[0][1]
   .replace('__ROOM_TOKEN__','testroom')
   .replace('__ROOM_FORMAT__',format)
   .replace('__YOUTUBE_ID__','M7lc1UVf-VE')
   .replace('__SOURCE_ID__',options.queue?'11':'1');
 element('cinemaSocialAnchor').parentNode=element('roomMain');
 element('roomSide').parentNode=element('roomMain');
 vm.runInNewContext(script,context,{timeout:3000,filename:'watch.html/inline.js'});
 return {elements,element,window,document,posts,shared,loginCalls,permissionChanges,queueActions,socialActions,kickActions,displayActions,sockets,
   rtcPeers,livePosts,nativeViewport,
   setLiveSession(value){activeLiveSession=value},
   refreshLiveStatus(){return context.refreshLiveStatus()},
   pendingOfferCount(){return pendingOfferResolves.length},
   releaseOffers(){for(const finish of pendingOfferResolves.splice(0))finish()},
   runIntervals(){for(const callback of intervalCallbacks)callback()},yt(){return ytOptions},
   getMuted(){return ytMuted},getYtPosition(){return ytPosition},getSeekCalls(){return seekCalls},
   setShared(s){shared=s},getShared(){return shared},listen:listeners,windowListen:windowListeners,presence,
   blockNextPlay(value){shouldBlock=value},
   fireYouTubeState(state){ytState=state;ytOptions.events.onStateChange({data:state})},
   fireAutoplayBlocked(){ytOptions.events.onAutoplayBlocked()},

   runTimeouts(maxDelay){
    const due=timeoutCalls.filter(t=>t.delay<=maxDelay);
    timeoutCalls=timeoutCalls.filter(t=>t.delay>maxDelay);
    for(const t of due)t.fn();
   },pendingTimeouts(){return timeoutCalls.map(t=>t.delay)}
  };
}
const tick=()=>new Promise(resolve=>setImmediate(resolve));
(async()=>{
 const y=makeMock('youtube');
 await tick();await tick();
 assert(y.yt(),'YT Player must be loaded');
 assert.equal(y.loginCalls.length,1,'QR PIN automatically authenticates once');
 assert(y.element('accessGate').hidden,'valid QR PIN hides secure join gate');
 assert(!y.element('ownerTools').hidden,'host session sees private owner permissions');
 assert.equal(y.yt().playerVars.controls,0,'official hidden-control flag');
 assert.equal(y.yt().playerVars.fs,0,'native fullscreen button disabled');
 assert.equal(y.yt().playerVars.playsinline,1,'mobile player remains inline');
 assert(y.element('overlay').hidden,'no overlay over the ready YouTube player');
 assert(!y.element('activateCard').hidden,'first device activation prompt visible');
 assert(!y.element('activateNow').disabled,'activation button available after YouTube loads');
 assert(y.element('activateHint').textContent.includes('cada teléfono'),'first-start instructions mention per-browser gesture');
 assert.equal(y.getSeekCalls(),0,'remote play must not seek an unarmed YouTube player');
 y.element('sync').onclick();
 await tick();await tick();
 assert.equal(y.getSeekCalls(),0,'manual sync cannot thrash YouTube buffer before activation');


 y.element('full').onclick();
 assert(y.element('body').classList.contains('theater-open'),'theater mode opens');
 assert(y.element('stage').calledNative!==true,'no insecure Fullscreen API call');
 assert(!y.element('stage').classList.contains('controls-visible'),'cinema begins clean, controls invisible');
 assert.equal(y.element('controlReveal').getAttribute('aria-expanded'),'false','rail is collapsed by default');
 assert(y.element('fitMode').hidden,'YouTube fit control must be hidden to prevent player cropping');
 y.element('controlReveal').onclick();
 assert(y.element('stage').classList.contains('controls-visible'),'tap rail opens dock');
 assert.equal(y.element('controlReveal').getAttribute('aria-expanded'),'true','rail reports expanded');
 y.runTimeouts(3500);
 assert(!y.element('stage').classList.contains('controls-visible'),'dock automatically hides after inactivity');
 y.element('controlReveal').onclick();
 y.element('dockPin').onclick();
 assert.equal(y.element('dockPin').getAttribute('aria-pressed'),'true','pin controls are activated');
 y.runTimeouts(3500);
 assert(y.element('stage').classList.contains('controls-visible'),'pinned controls stay visible');
 y.element('dockPin').onclick();
 y.runTimeouts(3500);
 assert(!y.element('stage').classList.contains('controls-visible'),'unpinned controls auto-hide');
 y.element('controlReveal').onclick();
 y.element('dockLock').onclick();
 assert(!y.element('stage').classList.contains('controls-visible'),'lock immediately hides controls');
 assert(y.element('railCaption').textContent.includes('Bloqueado'),'lock state is announced');
 y.element('controlReveal').onclick();
 assert(y.element('stage').classList.contains('controls-visible'),'tap rail explicitly unlocks controls');
 y.element('theaterExit').onclick();
 assert(!y.element('body').classList.contains('theater-open'),'theater exit restores regular layout');

 await tick();
 // Real Chrome may reject scripted play; a blocked device must not be
 // marked as playing until the real YouTube onStateChange PLAYING arrives.
 y.blockNextPlay(true);
 y.element('activateNow').onclick();
 await tick();await tick();
 assert(!y.element('activateCard').hidden,'autoplay block must reopen local activation');
 assert(y.element('activateTitle').textContent.includes('bloqueada'),'blocked state is visible');
 assert(y.presence.some(x=>x.status==='blocked'),'presence reports blocked browser');
 const seeksAtBlock=y.getSeekCalls();
 y.element('sync').onclick();
 await tick();await tick();
 assert.equal(y.getSeekCalls(),seeksAtBlock,'blocked YouTube player must not be re-seeked repeatedly');

 y.blockNextPlay(false);
 y.element('activateNow').onclick();
 await tick();await tick();
 assert(y.element('activateCard').hidden,'real playback confirmation hides prompt');
 assert(y.presence.some(x=>x.status==='playing'),'presence contains verified playing status');
 y.runIntervals();
 assert(y.element('stage').classList.contains('cinema-pause-visible'),'authorized active player shows Pause icon');
 assert.equal(y.element('seek').style['--cinema-progress'],(y.getYtPosition()/120*100).toFixed(2)+'%','timeline fill matches playback position');
 y.fireYouTubeState(3);
 const bufferingSeekCalls=y.getSeekCalls();
 y.element('sync').onclick();
 await tick();await tick();
 assert.equal(y.getSeekCalls(),bufferingSeekCalls,'buffering YouTube player is never re-seeked');
 y.fireYouTubeState(1);

 const initialPosts=y.posts.length;
 y.element('play').onclick();
 await tick();await tick();
 assert.equal(y.posts.length,initialPosts,'join active room must never broadcast play / rewind');
 assert(Math.abs(y.getYtPosition()-42)<0.01,'join seeks to the shared current time');
 y.element('sound').onclick();
 assert(y.getMuted(),'local sound is muted without modifying room');
 y.element('pause').onclick();await tick();await tick();
 assert.equal(y.posts.at(-1).action,'pause','pause is shared when requested');
 y.runIntervals();
 assert(!y.element('stage').classList.contains('cinema-pause-visible'),'paused player shows Play icon');
 // A user may preload / authorize while the room is paused. This must
 // not broadcast Play, and it must leave the local player paused but ready.
 const yPaused=makeMock('youtube');
 yPaused.setShared({playing:false,position:12,revision:2,connected:2,playingClients:0,blocked:0});
 await tick();await tick();
 const beforeArming=yPaused.posts.length;
 yPaused.element('activateNow').onclick();
 await tick();await tick();
 assert.equal(yPaused.posts.length,beforeArming,'arming while paused never starts whole room');
 assert(yPaused.element('activateCard').hidden,'verified priming leaves device ready');
 assert(yPaused.presence.some(x=>x.status==='ready'),'priming sends readiness');
 // Shorts / YouTube VOD ending: do NOT keep seeking beyond the duration
 // (YouTube may jump to its first frame on seekTo(duration)).
 const short=makeMock('youtube');
 await tick();await tick();
 short.element('activateNow').onclick();
 await tick();await tick();
 short.setShared({playing:true,ended:false,position:119.8,revision:4,connected:2,playingClients:1,blocked:0});
 short.element('sync').onclick();
 await tick();await tick();
 short.fireYouTubeState(0); // YT.PlayerState.ENDED
 await tick();await tick();
 assert.equal(short.posts.at(-1).action,'end','YouTube ENDED sends terminal signal');
 assert.equal(short.posts.at(-1).revision,'4','end carries original room revision');
 assert.equal(short.getShared().ended,true,'room stops at end of the video');
 assert.equal(short.getShared().playing,false,'room no longer playing after ENDED');
 assert(short.element('partyState').textContent.includes('finalizado'),'ended status is visible');
 assert(short.element('play').textContent.includes('de nuevo'),'the play button becomes Replay');
 const seekCountAtEnd=short.getSeekCalls();
 const commandCountAtEnd=short.posts.length;
 short.element('sync').onclick();
 await tick();await tick();
 short.fireYouTubeState(0);
 await tick();await tick();
 assert.equal(short.getSeekCalls(),seekCountAtEnd,'no seek to end or zero after terminal state');
 assert.equal(short.posts.length,commandCountAtEnd,'end event is idempotent, no infinite commands');
 // Delayed HTTP GET from an earlier poll must NOT clear the ended state.
 const currentEndedState={...short.getShared()};
 short.setShared({...currentEndedState,ended:false,playing:true,revision:4,position:119.8});
 short.element('sync').onclick();
 await tick();await tick();
 assert(short.element('partyState').textContent.includes('finalizado'),'stale poll cannot unlock terminal state');
 assert(short.element('play').textContent.includes('de nuevo'),'stale poll cannot revert replay button');
 assert.equal(short.getSeekCalls(),seekCountAtEnd,'stale poll does not seek to restart frame');
 short.setShared(currentEndedState);
 short.element('sync').onclick();await tick();await tick();
 short.element('play').onclick(); // user explicitly chooses replay
 await tick();await tick();
 assert.equal(short.posts.at(-1).action,'replay','replay is explicit, never automatic');
 assert.equal(short.getShared().ended,false,'replay resets terminal state');
 assert.equal(short.getShared().playing,true,'replay restarts shared playback');
 assert(short.getSeekCalls()>seekCountAtEnd,'explicit replay seeks to start once');

 const shortDelayed=makeMock('youtube');
 await tick();await tick();
 shortDelayed.element('activateNow').onclick();
 await tick();await tick();
 shortDelayed.setShared({playing:true,ended:false,position:1,revision:8,connected:2,playingClients:2,blocked:0});
 shortDelayed.element('sync').onclick();await tick();await tick();
 const beforeDelayed=shortDelayed.posts.length;
 shortDelayed.fireYouTubeState(0); // stale ENDED arriving after a replay
 await tick();await tick();
 assert.equal(shortDelayed.posts.length,beforeDelayed,'stale ENDED near start cannot terminate replay');
 // Even if YouTube's previous playhead still reports the old video's final
 // timestamp, the *new server clock* must take precedence.
 shortDelayed.setShared({playing:true,ended:false,position:0,revision:9,connected:2,playingClients:2,blocked:0});
 shortDelayed.element('sync').onclick();await tick();await tick();
 const newRevisionActions=shortDelayed.posts.length;
 shortDelayed.fireYouTubeState(0);
 await tick();await tick();
 assert.equal(shortDelayed.posts.length,newRevisionActions,'late ENDED with stale local clock cannot end fresh replay');

 const jumps=makeMock('mp4');
 await tick();await tick();
 jumps.element('movie').onloadedmetadata();
 jumps.element('movie').currentTime=75;
 jumps.element('jumpStep').onclick(); // from 10 to 30 seconds
 assert.equal(jumps.element('back').textContent,'30','back skip interval is configurable');
 assert.equal(jumps.element('back').getAttribute('aria-label'),'Retroceder 30 segundos');
 assert.equal(jumps.element('cinemaCenterBack').textContent,'30');
 assert.equal(jumps.element('forward').textContent,'30','forward skip interval is configurable');
 assert.equal(jumps.element('forward').getAttribute('aria-label'),'Avanzar 30 segundos');
 jumps.element('back').onclick();await tick();await tick();
 assert.equal(jumps.posts.at(-1).action,'seek','skip uses shared seek');
 assert.equal(Number(jumps.posts.at(-1).time),45,'configured -30 second seek');
 jumps.element('jumpStep').onclick(); // from 30 to 5 seconds
 assert.equal(jumps.element('forward').textContent,'5','5s skip selector');
 assert.equal(jumps.element('cinemaCenterForward').textContent,'5');
 assert.equal(jumps.element('cinemaCenterForward').getAttribute('aria-label'),'Avanzar 5 segundos');
 jumps.element('forward').onclick();await tick();await tick();
 assert.equal(Number(jumps.posts.at(-1).time),80,'configured +5 second seek');
 // Owner may grant guest controls without leaking ownerSecret in QR.
 const guest=makeMock('youtube',{owner:false});
 await tick();await tick();await tick();
 assert(guest.element('accessGate').hidden,'guest QR authorizes through PIN');
 assert(guest.element('ownerTools').hidden,'guest never receives owner UI');
 assert(guest.element('pause').disabled,'guest cannot pause host-only room');
 assert(!guest.element('stage').classList.contains('cinema-pause-visible'),'restricted guest retains actionable Play icon');
 guest.element('pause').onclick();
 await tick();
 assert.equal(guest.posts.length,0,'guest cannot issue pause when host-only');
 // Guest paused rooms must offer a useful Play control without bypassing permissions.
 guest.setShared({...guest.getShared(),playing:false,revision:2});
 guest.element('sync').onclick();await tick();await tick();
 assert.equal(guest.element('play').disabled,false,
  'guest Play must not be permanently disabled in a paused room');
 assert.match(guest.element('play').textContent,/Cómo reproducir/,
  'guest should see the reason playback cannot start');
 guest.element('play').onclick();await tick();
 assert.equal(guest.posts.length,0,
  'guest cannot send unauthorized shared play while host has paused the room');
 const guestNoCode=makeMock('mp4',{owner:false,noPin:true});
 await tick();await tick();
 assert(!guestNoCode.element('accessGate').hidden,'no-PIN URL opens entry gate');
 assert.equal(guestNoCode.loginCalls.length,0,'no automatic login without a code');
 assert(!guestNoCode.element('movie').src,'player never initializes before authentication');
 const badPin=makeMock('mp4',{rejectPin:true});
 await tick();await tick();
 assert(!badPin.element('accessGate').hidden,'incorrect PIN cannot load media');
 assert(!badPin.element('movie').src,'failed login does not initialize player');
 y.element('toggleGuestControls').onclick();
 await tick();await tick();
 assert.equal(y.permissionChanges.at(-1).allow,'true','host grants guest controls');
 assert(y.element('controlModeLabel').textContent.includes('invitados'),'permission status updated');
 const m=makeMock('mp4');
 await tick();
 assert.equal(m.element('movie').src,'/media/testroom?source=1','MP4 origin stays local and cache-busting supports queue switching');
 m.element('movie').onloadedmetadata();
 m.element('activateNow').onclick();
 await tick();await tick();
 m.setShared({playing:true,ended:false,position:119.8,revision:5,connected:2,playingClients:1,blocked:0});
 m.element('sync').onclick();await tick();await tick();
 m.element('movie').onended();
 await tick();await tick();
 assert.equal(m.getShared().ended,true,'MP4 ended event terminates shared room');
 assert.equal(m.posts.at(-1).action,'end','MP4 completion reports end once');
 const mp4Count=m.posts.length;
 m.element('sync').onclick();await tick();await tick();
 assert.equal(m.posts.length,mp4Count,'MP4 terminal state does not loop');

 m.element('full').onclick();
 assert(m.element('body').classList.contains('theater-open'),'MP4 uses same cinema mode');
 assert(!m.element('stage').classList.contains('controls-visible'),'MP4 theater also starts without icons');
 m.element('controlReveal').onclick();
 m.element('fitMode').onclick();
 assert(m.element('stage').classList.contains('video-cover'),'MP4 can opt in to filling the viewport');
 assert.equal(m.element('fitMode').getAttribute('aria-pressed'),'true','fit toggle enabled');
 m.element('fitMode').onclick();
 assert(!m.element('stage').classList.contains('video-cover'),'MP4 can restore uncropped fit');
 m.element('controlReveal').onclick();
 m.element('screen').onclick();
 assert(m.element('stage').classList.contains('controls-visible'),'tap on MP4 video reveals controls');
 m.element('screen').onclick();
 assert(!m.element('stage').classList.contains('controls-visible'),'second MP4 tap hides controls');
 m.element('controlReveal').onclick();
 m.element('dockLock').onclick();
 m.element('screen').onclick();
 assert(!m.element('stage').classList.contains('controls-visible'),'screen taps cannot unlock control lock');
 m.element('controlReveal').onclick();
 assert(m.element('stage').classList.contains('controls-visible'),'only the rail unlocks controls');


 const lateStartJoin=makeMock('mp4',{queue:true,staleStart:true});
 await tick();await tick();await tick();
 assert.equal(lateStartJoin.element('movie').src,'/media/testroom?source=12&epoch=1',
  'late join reloads source B even when both sources are MP4');
 assert(lateStartJoin.element('queueMeta').textContent.includes('2/2'),
  'late join restores exact playlist position');
 const queue=makeMock('mp4',{queue:true});
 await tick();await tick();await tick();
 assert.equal(queue.element('queueItems').children.length,2,'queue shows two room tracks');
 assert(!queue.element('queueHost').hidden,'host can manage watch queue');
 assert(queue.element('queueMeta').textContent.includes('2 vídeos'),'queue shows item count');
 queue.element('queueUrl').value='https://media.example.net/third.mp4';
 queue.element('queueTitle').value='Tercero';
 queue.element('queueAdd').onclick();
 await tick();await tick();
 assert.equal(queue.queueActions.at(-1).action,'add','host submits new playlist track');
 assert.equal(queue.getShared().queue.length,3,'playlist is shared server-side');
 queue.element('queueAuto').onclick();
 await tick();await tick();
 assert.equal(queue.getShared().autoNext,false,'host can disable auto-next');
 queue.element('queueNext').onclick();
 await tick();await tick();await tick();
 assert.equal(queue.getShared().source.format,'youtube','host next selects official YouTube track');
 assert(queue.element('youtubeHolder').hidden===false,'player changes source without new room');
 assert(queue.yt(),'YouTube player reinitializes after MP4');
 assert.equal(queue.getShared().sourceEpoch,2,'source epoch increments after switch');
 assert(queue.element('queueMeta').textContent.includes('2/3'),'queue index follows host next');


 // The destructive reference dialog must never remove a track after Cancel.
 const queueCancel=makeMock('mp4',{queue:true,confirm:false});
 await tick();await tick();await tick();
 const cancelRemove=queueCancel.element('queueItems').children[1].children.at(-1);
 await cancelRemove.onclick();await tick();
 assert.equal(queueCancel.getShared().queue.length,2,'cancel keeps queue');
 assert(!queueCancel.queueActions.some(a=>a.action==='remove'),'cancel sends no destructive request');
 const queueConfirm=makeMock('mp4',{queue:true,confirm:true});
 await tick();await tick();await tick();
 const confirmRemove=queueConfirm.element('queueItems').children[1].children.at(-1);
 await confirmRemove.onclick();await tick();await tick();
 assert(queueConfirm.queueActions.some(a=>a.action==='remove'),'confirmed removal uses actual endpoint');
 assert.equal(queueConfirm.getShared().queue.length,1,'only confirmed track removed');

 // The HTML snapshot may have been rendered before a host source switch.
 const lateJoin=makeMock('mp4',{queue:true});
 const lateState=lateJoin.getShared();
 lateJoin.setShared({...lateState,revision:6,sourceEpoch:2,queueIndex:1,
  source:{id:12,title:'Siguiente YouTube',format:'youtube',youtubeId:'M7lc1UVf-VE'},
  queue:lateState.queue.map(t=>({...t,current:t.id===12}))});
 await tick();await tick();await tick();
 assert.equal(lateJoin.element('youtubeHolder').hidden,false,
  'late join reconstructs current YouTube player instead of stale MP4 HTML');
 assert(lateJoin.yt(),'late join initializes the current YouTube source');
 const mp4Join=makeMock('mp4',{queue:true});
 const mp4State=mp4Join.getShared();
 mp4Join.setShared({...mp4State,revision:6,sourceEpoch:2,queueIndex:1,
  source:{id:13,title:'Segunda película MP4',format:'mp4',youtubeId:''},
  queue:[{id:11,title:'Primera película',format:'mp4',current:false},
   {id:13,title:'Segunda película',format:'mp4',current:true}]});
 await tick();await tick();await tick();
 assert.equal(mp4Join.element('movie').src,'/media/testroom?source=13&epoch=2',
  'late join switches between different MP4 sources, not just different formats');

 const diag=makeMock('mp4');
 await tick();await tick();
 assert(diag.element('diagPanel').hidden,'technical panel is hidden until requested');
 diag.element('diagToggle').onclick();
 assert(!diag.element('diagPanel').hidden,'diagnostics panel can be opened');
 assert(diag.element('diagGrid').children.length>=9,'diagnostics render browser measurements');
 assert(diag.element('diagGrid').children.some(c=>c.textContent.startsWith('Búfer disponible:')),
  'buffer metric is shown even if unavailable');
 const metric=diag.element('diagGrid').children[0];
 diag.runIntervals();
 assert.equal(diag.element('diagGrid').children[0],metric,'a metric refresh reuses its DOM node');
 diag.element('seek').value='61.4';
 diag.element('seek').oninput();
 diag.element('movie').ontimeupdate();
 assert.equal(diag.element('elapsed').textContent,'01:01','playback updates preserve the time being selected');
 diag.element('diagClose').onclick();
 assert(diag.element('diagPanel').hidden,'technical panel closes without affecting playback');
 const statusOutage={liveStatusUnavailable:true};
 const waiting=makeMock('mp4',statusOutage);
 await tick();await tick();await waiting.refreshLiveStatus();
 assert.match(waiting.element('liveStandbyStatus').textContent,/Reintentando/);
 statusOutage.liveStatusUnavailable=false;
 await waiting.refreshLiveStatus();
 assert.match(waiting.element('liveStandbyStatus').textContent,/no está compartiendo/);
 statusOutage.live=true;
 await waiting.refreshLiveStatus();
 assert.equal(waiting.element('liveSection').hidden,false,'live video appears when status recovers');
 const live=makeMock('mp4',{live:true});
 await tick();await tick();live.runIntervals();await tick();
 assert(!live.element('liveSection').hidden,'room browser discovers host LIVE SHARE');
 assert(live.element('liveInfo').textContent.includes('720'),'LIVE quality is advertised');
 const remote=makeMock('mp4');
 await tick();await tick();
 remote.element('tvModeToggle').onclick();
 assert(remote.element('body').classList.contains('tv-mode'),'10-foot layout enables manually');
 assert.equal(remote.element('tvModeToggle')['aria-pressed'],'true','TV mode accessible state');
 remote.document.activeElement=remote.element('play');
 let prevented=false;
 remote.listen.keydown({key:'ArrowRight',preventDefault(){prevented=true}});
 assert(prevented,'D-pad navigation prevents page scroll');
 assert.equal(remote.document.activeElement.id,'pause','remote right moves to nearest button');
 remote.document.activeElement=remote.element('pinInput');
 remote.document.activeElement.tagName='INPUT';
 remote.listen.keydown({key:'ArrowRight',preventDefault(){throw Error('input must not be hijacked')}});
 assert.equal(remote.document.activeElement.id,'pinInput','remote avoids active text fields');
 remote.element('tvModeToggle').onclick();
 assert(!remote.element('body').classList.contains('tv-mode'),'TV mode can be turned off');
 assert.equal(remote.element('tvModeToggle')['aria-pressed'],'false','TV mode restores accessible state');
 // PIN-only tablet link starts a silent second-screen role.
 const sidecar=makeMock('mp4',{queue:true,companion:true,social:true,owner:false,websocket:true});
 await tick();await tick();
 assert(!sidecar.element('companionIntro').classList.contains('cz-not-current'),
  'tablet invitation opens the companion instead of the player');
 assert(sidecar.element('stage').classList.contains('cz-not-current'),
  'companion keeps video stage hidden');
 assert(!sidecar.element('socialSection').classList.contains('cz-not-current')&&
  !sidecar.element('queueSection').classList.contains('cz-not-current')&&
  !sidecar.element('roomPeople').classList.contains('cz-not-current'),
  'tablet shows chat, queue and people simultaneously');
 assert(!String(sidecar.element('movie').src||'').includes('/media/'),
  'tablet must not download the movie while used as a sidecar');
 assert(sidecar.presence.some(p=>p.caps.includes('device=tablet')&&p.status==='ready'),
  'tablet reports correct sidecar role, not active video');
 const nowPlaying=sidecar.getShared();
 nowPlaying.participants=[{id:'tvAndroidDevice12345',name:'Salón',
  state:'playing',capabilities:'engine=media3,device=tv',owner:false}];
 nowPlaying.primaryDisplayId='tvAndroidDevice12345';
 nowPlaying.revision++;
 sidecar.setShared(nowPlaying);
 assert(sidecar.sockets.length>0,'sidecar opens authenticated room state WebSocket');
 sidecar.sockets[0].state(nowPlaying);await tick();await tick();
 assert.equal(sidecar.element('companionDisplay').textContent,'Salón',
  'tablet sees owner-selected primary TV');
 assert.equal(sidecar.element('companionTitle').textContent,'Primer vídeo',
  'tablet mirrors current playback metadata');
 assert(sidecar.element('companionPlay').disabled,'tablet guest respects host playback permissions');
 sidecar.element('sideQueue').onclick();
 assert.equal(sidecar.element('roomSide')['data-pane'],'queue','the tablet switches to the shared queue');
 assert.equal(sidecar.element('sideQueue')['aria-pressed'],'true');
 assert(!String(sidecar.element('movie').src||'').includes('/media/'),
  'tablet receiving playback events must not start a hidden player');
 sidecar.element('companionWatchHere').onclick();
 assert(!sidecar.element('stage').classList.contains('cz-not-current'),
  'tablet can explicitly open the video player');
 assert(String(sidecar.element('movie').src||'').includes('/media/'),
  'video playback only initializes on explicit local request');
 const imperialDevices=makeMock('mp4',{websocket:true});
 await tick();await tick();
 const tvState={...imperialDevices.getShared(),revision:2,participants:[
  {id:'tvAndroidDevice12345',name:'Salón',state:'ready',owner:false,capabilities:'device=tv;engine=media3'},
  {id:'mobileDevice12345',name:'Móvil',state:'ready',owner:false,capabilities:'device=phone'}
 ]};
 imperialDevices.setShared(tvState);imperialDevices.sockets[0].state(tvState);
 await tick();await tick();
 imperialDevices.element('cinemaDevices').onclick();
 assert(imperialDevices.element('cinemaDevicePanel').open,'device settings open the actual receiver list');
 assert.equal(imperialDevices.element('cinemaDeviceList').children.length,2,'only connected TV and current device are shown');
 const tvSelect=imperialDevices.element('cinemaDeviceList').children[1].children.at(-1);
 assert.equal(tvSelect.textContent,'Continuar aquí');
 await tvSelect.onclick();await tick();await tick();
 assert.equal(imperialDevices.displayActions.length,1,'owner selection uses the authenticated display route');
 assert.equal(imperialDevices.displayActions[0].id,'tvAndroidDevice12345');
 const imperialGuest=makeMock('mp4',{owner:false,websocket:true});
 await tick();await tick();
 imperialGuest.sockets[0].state(tvState);await tick();await tick();
 imperialGuest.element('cinemaDevices').onclick();
 assert.equal(imperialGuest.element('cinemaDeviceList').children[1].children.length,2,'guest sees TV state but no owner action');
 assert.equal(imperialGuest.displayActions.length,0);
 const organized=makeMock('mp4',{live:true,websocket:true});
 await tick();await tick();
 assert(!organized.element('stage').classList.contains('cz-not-current'),
  'the movie stage must be initial visible destination');
 organized.element('openParty').onclick();
 assert(!organized.element('stage').classList.contains('cz-not-current'),
  'movie stage remains visible when opening the contextual room sheet');
 assert(organized.element('body').classList.contains('cinema-social-open'),
  'the room shortcut must open the real social sheet');
 assert(organized.element('body').classList.contains('cinema-chat-docked'),'chat uses non-modal dock');
 assert(!organized.element('socialSection').classList.contains('cz-not-current'),'chat panel is visible');
 organized.element('sideQueue').onclick();
 assert.equal(organized.element('roomSide')['data-pane'],'queue','queue opens in the contextual room panel');
 organized.element('cinemaSideClose').onclick();
 assert(!organized.element('body').classList.contains('cinema-social-open'),'sheet closes without navigating away');
 organized.element('czTabLive').onclick();
 organized.element('liveChat').onclick();
 assert(!organized.element('liveSection').classList.contains('cz-not-current'),'opening chat must not navigate away from LIVE');
 assert(organized.element('stage').classList.contains('cz-not-current'),'do not switch LIVE to movie');
 assert(organized.element('body').classList.contains('cinema-chat-docked'),'LIVE uses the same dock');
 organized.element('cinemaSideClose').onclick();
 assert(!organized.element('liveSection').classList.contains('cz-not-current'),'closing chat preserves LIVE');
 organized.element('czTabParty').onclick();
 assert(organized.element('stage').classList.contains('cz-not-current'),
  'full room workspace remains available through its tab');
 assert(!organized.element('queueSection').classList.contains('cz-not-current'),
  'the shared playlist must be available in Mi sala');
 assert(!organized.element('roomPeople').classList.contains('cz-not-current'),
  'participants and playlist must be grouped in the same room workspace');
 assert.equal(organized.element('czTabParty')['aria-selected'],'true',
  'the grouped room tab must expose aria-selected');
 organized.element('czTabParty').onclick();
 assert(!organized.element('roomPeople').classList.contains('cz-not-current'),
  'reselecting Mi sala must keep the participants visible');
 organized.element('czTabInfo').onclick();
 assert(!organized.element('infoDashboard').hidden,
  'LUMEN options show illustrated destinations rather than all technical panels');
 organized.element('infoDiagnostics').onclick();
 assert(organized.element('infoDashboard').hidden,
  'opening diagnostics replaces the gallery');
 assert(!organized.element('infoBack').hidden,'focused view has an explicit way back');
 assert(!organized.element('diagPanel').hidden,
  'the diagnostic card directly opens the working measurements');
 organized.element('infoBackButton').onclick();
 assert(!organized.element('infoDashboard').hidden,'Back restores the illustrated gallery');
 organized.element('infoQuality').onclick();
 assert(!organized.element('statsSection').classList.contains('cz-detail-hidden'),
  'quality card reveals actual playback metrics');
 assert(organized.element('infoDetails').classList.contains('cz-detail-hidden'),
  'unrelated explanations remain hidden');
 organized.element('infoBackButton').onclick();
 organized.element('infoTV').onclick();
 assert(organized.element('body').classList.contains('tv-mode'),
  'TV card activates large-screen navigation');
 organized.element('infoTV').onclick();
 assert(!organized.element('body').classList.contains('tv-mode'),
  'TV card switches TV mode back off');
 assert(!organized.element('statsSection').classList.contains('cz-not-current'),
  'technical details only appear in Opciones');
 assert(!organized.element('diagLauncher').classList.contains('cz-not-current'),
  'diagnostic toggle must remain accessible from Opciones');
 organized.element('openDirect').onclick();
 assert(!organized.element('liveSection').classList.contains('cz-not-current'),
  'LIVE destination accessible even when capture is stopped');
 organized.element('czTabPlayer').onclick();
 assert(!organized.element('stage').classList.contains('cz-not-current'),
  'switching back to player should restore screen without remount');
 assert.equal(organized.sockets.length,1,
  'tab navigation must not recreate session WebSocket connections');
 // Sala Viva updates the shared session, not a local-only animation.
 const social=makeMock('mp4',{social:true,websocket:true});
 await tick();await tick();
 assert(!social.element('socialModeration').hidden,'host sees discussion moderation');
 const messageBox=social.element('socialText');
 messageBox.value='<img src=x onerror=alert(1)>';
 await social.element('socialForm').onsubmit({preventDefault(){}});
 await tick();
 assert.equal(social.socialActions[0].action,'send','chat is posted to room API');
 assert.equal(social.socialActions[0].kind,'chat','chat action type included');
 assert.equal(messageBox.value,'','successful chat clears input');
 const socialRow=social.element('socialFeed').children[0];
 assert.equal(socialRow.children[1].textContent,'<img src=x onerror=alert(1)>',
  'chat text is inert even when it resembles HTML');
 await social.element('reactWatchFire').onclick();
 await tick();
 assert(social.socialActions.some(a=>a.kind==='reaction'&&a.text==='🔥'),
  'quick reactions posted to authenticated social endpoint');
 assert(social.element('socialPulse').textContent.includes('🔥'),
  'reactions appear in video-adjacent pulse, not over movie controls');
 await social.element('socialToggle').onclick();
 await tick();
 assert(social.element('socialText').disabled,'host mute disables composition');
 assert(social.element('reactWatchHeart').disabled,'host mute disables reactions');
 await social.element('socialToggle').onclick();
 await tick();
 assert(!social.element('socialText').disabled,'unmute restores composition');
 await social.element('socialClear').onclick();
 await tick();
 assert.equal(social.getShared().social.events.length,0,'host moderation clears chat');
 assert.equal(social.sockets.length,1,'social never opens a new WebSocket');

 // This is a guest flow. The default mock is an owner, who intentionally stays on the player tab.
 const ultimateMovie=makeMock('mp4',{social:true});
 await tick();await tick();
 const retainedMovie=ultimateMovie.element('movie');
 retainedMovie.onloadedmetadata();
 ultimateMovie.element('activateNow').onclick();await tick();await tick();
 ultimateMovie.element('socialText').value='Borrador de película';
 ultimateMovie.element('czTabParty').onclick();
 assert(ultimateMovie.element('stage').classList.contains('ultimate-mini'),'movie becomes mini-player in conversation');
 assert(!ultimateMovie.element('stage').classList.contains('cz-not-current'),'movie remains visible in conversation');
 ultimateMovie.element('sidePeople').onclick();
 assert.equal(ultimateMovie.element('roomSide')['data-pane'],'people','people remain accessible beside media');
 ultimateMovie.element('sideChat').onclick();
 assert.equal(ultimateMovie.element('socialText').value,'Borrador de película','conversation draft retained');
 ultimateMovie.element('ultimateVideoExpand').onclick();
 assert.equal(ultimateMovie.element('movie'),retainedMovie,'no replacement movie element');
 assert(!ultimateMovie.element('stage').classList.contains('ultimate-mini'),'expand restores complete player');
 ultimateMovie.element('full').onclick();
 ultimateMovie.element('cinemaChat').onclick();
 assert(ultimateMovie.element('stage').classList.contains('movie-chat-open'),'movie fullscreen chat uses separate panel');
 assert(ultimateMovie.element('body').classList.contains('theater-open'),'opening chat retains movie cinema mode');
 assert.equal(ultimateMovie.element('roomSide').parentNode,ultimateMovie.element('stage'),'movie chat remains within fullscreen root');
 assert.equal(ultimateMovie.element('movie'),retainedMovie,'movie chat never replaces media');
 const previousMovieMute=!!retainedMovie.muted;
 ultimateMovie.element('movieChatSound').onclick();
 assert.equal(!!retainedMovie.muted,!previousMovieMute,'compact sound operates on existing player');
 assert(ultimateMovie.element('stage').classList.contains('movie-chat-open'),'sound keeps movie chat open');
 ultimateMovie.element('movieChatSettings').onclick();
 assert(ultimateMovie.element('stage').classList.contains('movie-chat-open'),'movie settings keep chat open');
 ultimateMovie.element('cinemaSettingsClose').onclick();
 ultimateMovie.element('screen').ondblclick({preventDefault(){}});
 assert(!ultimateMovie.element('stage').classList.contains('movie-chat-open'),'movie double click closes only chat');
 assert(ultimateMovie.element('body').classList.contains('theater-open'),'double click retains cinema');
 ultimateMovie.element('cinemaChat').onclick();
 ultimateMovie.element('movieChatClose').onclick();
 assert(!ultimateMovie.element('stage').classList.contains('movie-chat-open'),'closing movie chat restores full screen');
 assert(ultimateMovie.element('body').classList.contains('theater-open'),'closing chat preserves movie cinema mode');
 ultimateMovie.element('theaterExit').onclick();
 const liveRtc=makeMock('mp4',{live:true,liveWebRTC:true,owner:false});
 await tick();await tick();liveRtc.runIntervals();await tick();
 assert.equal(liveRtc.element('czTabLive').getAttribute('aria-selected'),'true',
  'active LIVE automatically selects the guest LIVE tab before opening its controls');
 await liveRtc.element('liveJoin').onclick();
 await tick();await tick();
 assert.equal(liveRtc.rtcPeers.length,1,'guest creates exactly one WebRTC peer');
 assert.equal(liveRtc.rtcPeers[0].config.iceServers.length,0,
  'WebRTC signaling stays LAN-only without external STUN or TURN');
 assert(liveRtc.livePosts.some(p=>p.action==='offer'),'SDP offer sent to authenticated LAN room');
 assert(liveRtc.livePosts.some(p=>p.action==='ice'),'early ICE is queued and flushed after offer');
 liveRtc.runIntervals();await tick();await tick();
 assert.equal(liveRtc.rtcPeers[0].remoteDescription.type,'answer',
  'guest installs host SDP answer');
 assert(liveRtc.rtcPeers[0].ice.length>0,'guest installs host trickle ICE');
 liveRtc.rtcPeers[0].ontrack({streams:[{id:'video-stream'}]});
 assert.equal(liveRtc.element('liveVideo').srcObject.id,'video-stream','guest attaches received stream');
 assert(!liveRtc.element('liveVideo').hidden,'LIVE video visible after remote track');
 assert(!liveRtc.element('liveFrame').hidden,'responsive LIVE viewport shown with track');
 liveRtc.element('liveVideo').videoWidth=1920;
 liveRtc.element('liveVideo').videoHeight=1080;
 liveRtc.element('liveVideo').onresize();
 assert(liveRtc.element('livePictureInfo').textContent.includes('Horizontal'),
  'real stream resize should update LAN landscape indicator');
 assert.equal(liveRtc.element('liveFrame').style.aspectRatio,'1920/1080',
  'frame must match real landscape video aspect, not fixed 16:9 browser viewport');
 assert(Math.abs(Number(liveRtc.element('liveFrame').style['--live-aspect'])-1920/1080)<0.001,
  'CSS should receive the current aspect ratio without cropping');
 liveRtc.element('liveRotate').onclick();
 assert(liveRtc.element('liveFrame').classList.contains('manual-rotate'),
  'LAN guest manual rotation not activated');
 assert(liveRtc.element('livePictureInfo').textContent.includes('Vertical'),
  'LAN guest manual rotation must invert aspect');
 assert.equal(liveRtc.element('liveFrame').style.aspectRatio,'1080/1920',
  'manual 90-degree rotation changes container geometry without cropping');
 liveRtc.element('liveFit').onclick();
 assert(liveRtc.element('liveFrame').classList.contains('cover'),
  'LAN LIVE fit-to-cover control did not apply');
 await liveRtc.element('liveFullscreen').onclick();
 assert(liveRtc.element('liveSection').classList.contains('live-expanded'),
  'LAN insecure origin must use fullscreen CSS fallback');
 assert.equal(liveRtc.nativeViewport.at(-1),true,'embedded receiver expands Android viewport');
 assert.equal(liveRtc.element('liveVideo').controls,false,'only Imperial video controls are visible');
 const beforeChatPeer=liveRtc.rtcPeers[0],beforeChatPosts=liveRtc.livePosts.length;
 liveRtc.element('socialText').value='Borrador';
 liveRtc.element('liveFullChat').onclick();
 assert(liveRtc.element('liveSection').classList.contains('live-chat-open'),'immersive chat dock opens');
 assert(liveRtc.element('liveSection').classList.contains('live-expanded'),'chat must not leave fullscreen');
 assert.equal(liveRtc.element('roomSide').parentNode,liveRtc.element('liveSection'),'chat is within fullscreen root');
 liveRtc.element('liveFullChat').onclick();
 assert(!liveRtc.element('liveSection').classList.contains('live-chat-open'),'close restores full video width');
 assert.equal(liveRtc.element('roomSide').parentNode,liveRtc.element('roomMain'),'original chat panel restored');
 assert.equal(liveRtc.element('socialText').value,'Borrador','draft is retained');
 assert.equal(liveRtc.rtcPeers[0],beforeChatPeer,'no peer replacement on chat toggle');
 assert.equal(liveRtc.livePosts.length,beforeChatPosts,'no signaling on chat toggle');
 liveRtc.element('liveFullChat').onclick();
 await liveRtc.element('liveLandscape').onclick();
 assert(liveRtc.element('liveState').textContent.includes('Bloqueo horizontal no compatible'),
  'LAN browser should explain unsupported orientation lock');
 await liveRtc.element('liveFullscreen').onclick();
 assert(!liveRtc.element('liveSection').classList.contains('live-expanded'),
  'LAN fullscreen fallback must exit');
 assert.equal(liveRtc.nativeViewport.at(-1),false,'embedded receiver restores native layout');
 const retainedStream=liveRtc.element('liveVideo').srcObject;
 liveRtc.element('czTabParty').onclick();
 assert(liveRtc.element('roomMain').classList.contains('ultimate-party'),'conversation workspace opens');
 assert(liveRtc.element('liveSection').classList.contains('ultimate-mini'),'LIVE is shown in conversation mini-player');
 assert(!liveRtc.element('liveSection').classList.contains('cz-not-current'),'LIVE remains visible in chat');
 assert.equal(liveRtc.element('liveVideo').srcObject,retainedStream,'chat retains same media stream');
 assert.equal(liveRtc.rtcPeers[0],beforeChatPeer,'chat retains existing peer');
 assert.equal(liveRtc.livePosts.length,beforeChatPosts,'chat workspace does not renegotiate RTC');
 liveRtc.element('czTabLive').onclick();
 assert(!liveRtc.element('liveSection').classList.contains('ultimate-mini'),'return restores normal LIVE');
 assert.equal(liveRtc.element('liveVideo').srcObject,retainedStream,'return retains same stream');
 assert.equal(liveRtc.element('liveVideo').controls,false,'Imperial controls remain active outside fullscreen');
 assert(!liveRtc.element('liveSection').classList.contains('live-chat-open'),'fullscreen exit clears immersive chat');
 assert.equal(liveRtc.element('roomSide').parentNode,liveRtc.element('roomMain'),'fullscreen exit restores panel');
 liveRtc.element('liveLeave').onclick();
 await tick();
 assert(liveRtc.livePosts.some(p=>p.action==='leave'),'leaving one guest notifies host');
 assert.equal(liveRtc.rtcPeers[0].connectionState,'closed','viewer cleanup closes WebRTC connection');
 assert(!liveRtc.element('liveFrame').classList.contains('manual-rotate'),
  'leaving LIVE must reset the previous rotation before next entry');
 assert(!liveRtc.element('liveFrame').classList.contains('cover'),
  'leaving LIVE must reset cover cropping');
 assert.equal(liveRtc.element('liveFrame').style.aspectRatio,'16/9',
  'leaving LIVE must discard stale stream dimensions');
 // Restoring a back-forward cached page cannot reopen a stream after a deliberate exit.
 assert.equal(liveRtc.window.sessionStorage.getItem('cz_live_optout_testroom'),'1',
  'receiver exit survives tab history/cache restoration');
 liveRtc.windowListen.pageshow({persisted:true});
 await tick();await tick();
 assert.equal(liveRtc.rtcPeers.length,1,'BFCache restore respects explicit LIVE exit');
 // Leaving and reentering must never reuse the old receiver or its ICE state.
 await liveRtc.element('liveJoin').onclick();await tick();await tick();
 assert.equal(liveRtc.rtcPeers.length,2,'reentry creates one fresh receiver');
 assert.equal(liveRtc.rtcPeers[1].connectionState,'connecting','fresh receiver remains active');
 liveRtc.rtcPeers[0].ontrack({streams:[{id:'stale-frame'}]});
 assert.notEqual(liveRtc.element('liveVideo').srcObject?.id,'stale-frame',
  'closed old track cannot overwrite the new session');
 liveRtc.rtcPeers[1].ontrack({streams:[{id:'fresh-frame'}]});
 assert.equal(liveRtc.element('liveVideo').srcObject.id,'fresh-frame',
  'second session attaches the new stream');
 await liveRtc.element('liveRetry').onclick();await tick();
 assert.equal(liveRtc.rtcPeers.length,3,'retry releases old peer and creates replacement');
 assert.equal(liveRtc.rtcPeers[1].connectionState,'closed','retry closes old receiver');
 // Simulate a delayed HTTP offer arriving *after* the user has already left.
 const rapidSession=new Map();
 const rapid=makeMock('mp4',{live:true,liveWebRTC:true,delayLiveOffers:true,sessionData:rapidSession});
 await tick();await tick();
 rapid.element('liveJoin').onclick();await tick();await tick();
 assert.equal(rapid.pendingOfferCount(),1,'first offer is pending');
 rapid.element('liveLeave').onclick();await tick();
 assert.equal(rapid.rtcPeers[0].connectionState,'closed','exit closes negotiating receiver');
 rapid.releaseOffers();await tick();await tick();
 const initialOffer=rapid.livePosts.find(p=>p.action==='offer');
 assert.equal(rapidSession.get('cz_live_peer_testroom'),'',
  'a late offer must not restore a peer after explicit exit');
 assert(rapid.livePosts.filter(p=>p.action==='leave'&&p.id===initialOffer.id).length>=2,
  'late host acknowledgement triggers a second cleanup');
 rapid.element('liveJoin').onclick();await tick();await tick();
 assert.equal(rapid.pendingOfferCount(),1,'rapid reentry creates a fresh offer');
 rapid.releaseOffers();await tick();await tick();
 assert.equal(rapid.rtcPeers.length,2,'rapid reentry does not duplicate RTC connections');
 assert.equal(rapid.rtcPeers[1].connectionState,'connecting','second receiver remains alive');
 const reboot=makeMock('mp4',{live:true,liveWebRTC:true,owner:false});
 await tick();await tick();await reboot.refreshLiveStatus();await tick();await tick();
 assert.equal(reboot.rtcPeers.length,1,'guest automatically opens the active capture');
 const stalePeer=reboot.rtcPeers[0];
 reboot.setLiveSession('projection-second');
 await reboot.refreshLiveStatus();await tick();await tick();
 assert.equal(stalePeer.connectionState,'closed','host capture restart closes stale WebRTC receiver');
 assert.equal(reboot.rtcPeers.length,2,'new host projection opens a new receiver without refreshing');
 assert(reboot.livePosts.filter(p=>p.action==='offer').length>=2,
  'receiver negotiates a fresh SDP offer after host restart');
 // Full reload reconstructs JS/SDP; this must restore an owner receiver.
 const ownerStorage=new Map();
 const ownerBefore=makeMock('mp4',{live:true,liveWebRTC:true,owner:true,sessionData:ownerStorage});
 await tick();await tick();
 assert.equal(ownerBefore.rtcPeers.length,0,
  'owner should not be forced to LIVE from the main player');
 ownerBefore.element('czTabLive').onclick();
 await ownerBefore.refreshLiveStatus();await tick();await tick();
 assert.equal(ownerBefore.rtcPeers.length,1,
  'host selecting LIVE must automatically create a receiver');
 const ownerReceiver=ownerBefore.rtcPeers[0];
 ownerReceiver.ontrack({streams:[{id:'owner-live-frame'}]});
 await ownerBefore.element('liveFullscreen').onclick();
 ownerBefore.element('liveFullChat').onclick();
 assert(ownerBefore.element('liveSection').classList.contains('live-chat-open'),
  'owner can dock chat after explicitly selecting LIVE');
 ownerBefore.element('liveFullChat').onclick();
 assert(!ownerBefore.element('liveSection').classList.contains('live-chat-open'),
  'owner can close chat without leaving the live receiver');
 assert.equal(ownerBefore.rtcPeers[0],ownerReceiver,'owner chat retains the receiver');
 await ownerBefore.element('liveFullscreen').onclick();
 ownerBefore.windowListen.pagehide();
 assert.equal(ownerBefore.rtcPeers[0].connectionState,'closed',
  'refresh cleans up only the previous tab receiver');
 const ownerAfter=makeMock('mp4',{live:true,liveWebRTC:true,owner:true,sessionData:ownerStorage});
 await tick();await tick();await ownerAfter.refreshLiveStatus();await tick();await tick();
 assert.equal(ownerAfter.rtcPeers.length,1,
  'full owner refresh reestablishes WebRTC without pressing Live again');
 const originalOwnerOffer=ownerBefore.livePosts.find(p=>p.action==='offer');
 const refreshedOwnerOffer=ownerAfter.livePosts.find(p=>p.action==='offer');
 assert(refreshedOwnerOffer,'refreshed host must send new SDP offer');
 assert.equal(refreshedOwnerOffer.previous,originalOwnerOffer.id,
  'refresh identifies the old same-tab peer so server can reclaim an orphan');
 ownerAfter.windowListen.pagehide();
 ownerAfter.windowListen.pageshow({persisted:true});
 await tick();await tick();await ownerAfter.refreshLiveStatus();await tick();await tick();
 assert.equal(ownerAfter.rtcPeers.length,2,
  'BFCache restore must establish fresh receiver after pagehide');
 // A transient Wi-Fi handoff must not tear down an RTC connection that
 // recovered before the disconnect grace period expires.
 const currentReceiver=ownerAfter.rtcPeers[1];
 currentReceiver.connectionState='disconnected';
 currentReceiver.onconnectionstatechange();
 assert(ownerAfter.pendingTimeouts().includes(3000),
  'a disconnected receiver gets a short recovery grace period');
 currentReceiver.connectionState='connected';
 currentReceiver.onconnectionstatechange();
 assert(!ownerAfter.pendingTimeouts().includes(3000),
  'a healed connection cancels its pending reconnect timer');
 assert.equal(currentReceiver.connectionState,'connected',
  'a successful temporary reconnection keeps the current video receiver');
 // Manual opt-out is not refresh and must prevent unwanted auto-join.
 ownerAfter.element('liveLeave').onclick();await tick();
 ownerAfter.windowListen.pageshow({persisted:true});await tick();await tick();
 await ownerAfter.refreshLiveStatus();await tick();
 assert.equal(ownerAfter.rtcPeers.length,2,
  'explicit Leave must never silently reopen the stream');
 const resumed=makeMock('mp4',{websocket:true});
 await tick();await tick();
 const previousSocket=resumed.sockets[0];
 previousSocket.open();
 resumed.document.hidden=true;
 resumed.listen.visibilitychange();
 resumed.document.hidden=false;
 resumed.listen.visibilitychange();
 await tick();await tick();
 assert.equal(resumed.sockets.length,1,'visibility resume preserves the healthy room socket');
 assert.equal(resumed.sockets[0],previousSocket,'visibility resume does not replace the active transport');
 assert.equal(resumed.loginCalls.length,1,'visibility resume does not unnecessarily reauthenticate');
 const admin=makeMock('mp4',{websocket:true});
 await tick();await tick();
 const adminData={...admin.getShared(),revision:12,
  participants:[{id:'guest_1234567890abcdef',name:'Invitado',state:'ready',owner:false},
   {id:'host_1234567890abcdef',name:'Anfitrión',state:'playing',owner:true}]};
 admin.setShared(adminData);
 admin.sockets[0].open();admin.sockets[0].state(adminData);await tick();await tick();
 assert(!admin.element('kickGuestTools').hidden,'owner can see guest removal controls');
 assert.equal(admin.element('kickGuestTools').children.length,1,'host never gets an expel button');
 const kickButton=admin.element('kickGuestTools').children[0];
 admin.sockets[0].state({...adminData,participants:adminData.participants.map(p=>({...p,state:'playing'}))});
 await tick();await tick();
 assert.equal(admin.element('kickGuestTools').children[0],kickButton,
  'periodic playback changes keep the guest control and its focus');
 await admin.element('kickGuestTools').children[0].onclick();await tick();
 assert.equal(admin.kickActions.length,1,'host submits authenticated kick request');
 assert.equal(admin.kickActions[0].id,'guest_1234567890abcdef','only target guest removed');
 const realtime=makeMock('mp4',{queue:true,websocket:true});
 await tick();await tick();
 assert.equal(realtime.sockets.length,1,'authenticated browser opens LAN WebSocket');
 assert(realtime.sockets[0].url.endsWith('/ws/testroom'),'WebSocket uses same-room endpoint');
 realtime.sockets[0].open();
 assert(realtime.element('queueConnection').textContent.includes('Tiempo real'),'WS live status visible');
 const pushed={...realtime.getShared(),queueRevision:8,revision:9,
  queue:[{id:11,title:'Primer vídeo',format:'mp4',current:true}]};
 realtime.sockets[0].state(pushed);
 await tick();await tick();
 assert(realtime.element('queueMeta').textContent.includes('1 vídeos'),
  'WS state updates queue without HTTP polling');
 realtime.runIntervals();
 assert(realtime.sockets[0].sent.some(s=>String(s).startsWith('ping:')),
  'client probes WebSocket round-trip delay');
 realtime.sockets[0].close();
 assert(realtime.element('queueConnection').textContent.includes('HTTP'),
  'connection loss activates fallback status');
 assert(realtime.pendingTimeouts().some(delay => delay >= 595 - 0.001 && delay <= 700),
  'unexpected WebSocket closure schedules first exponential reconnection');
 realtime.runTimeouts(700);
 assert.equal(realtime.sockets.length,2,'reconnect creates fresh authenticated socket');
 realtime.sockets[1].open();
 assert(realtime.element('queueConnection').textContent.includes('Tiempo real'),
  'WebSocket reconnect restores live transport');

 const h=makeMock('hls');
 await tick();
 assert.equal(h.element('movie').src,'/hls/testroom/master.m3u8?source=1','HLS source is pinned against host queue switching');
 console.log('PASS player-ui: shorts/end, autoplay/controls, configurable seek, immersive theater and local media');
})().catch(error=>{console.error(error);process.exitCode=1});
