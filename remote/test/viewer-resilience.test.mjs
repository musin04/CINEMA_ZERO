import assert from 'node:assert/strict';
import vm from 'node:vm';
import fs from 'node:fs';
const source=fs.readFileSync(new URL('../watch/viewer.js',import.meta.url),'utf8');

const room='a'.repeat(40),key='cz_remote_pin_'+room,peerKey='cz_remote_session_'+room;
const store=new Map([[key,'123456'],[peerKey,'b'.repeat(64)]]);
const sessionStorage={
  getItem:k=>store.get(k)||null,setItem:(k,v)=>store.set(k,String(v)),
  removeItem:k=>store.delete(k)
};
const classes=()=>({add(){},remove(){},contains(){return false},toggle(){return false}});
const elements=new Map();
const ids=['pin','join','disconnect','reconnect','activate','status','video','stage',
  'exitScreen','fullscreen','landscape','rotate','fit','pip','streamInfo',
  'gate','actions','quality','gateStatus'];
for(const id of ids)elements.set(id,{
  value:'',textContent:'',hidden:false,disabled:false,muted:false,
  classList:classes(),style:{setProperty(){}},listeners:new Map(),
  addEventListener(name,fn){this.listeners.set(name,fn)},
  setAttribute(name,value){this[name]=value;},getBoundingClientRect(){return {width:800,height:450}},
  play:async()=>{},pause(){},videoWidth:0,videoHeight:0
});
const callbacks={},pendingTimers=new Map(),peers=[];
let retiredSignal=null;
let timerSeq=0,joinAttempts=0,oldLeavePosts=0,heldPoll=null,holdNextPoll=false,rejectNextJoin=false,pollAttempts=0,pollFailure=0;
const ok=data=>({ok:true,status:200,json:async()=>data});
const fail=(status,error)=>({ok:false,status,json:async()=>({error})});
class Peer{
  constructor(){this.connectionState='connecting';this.remoteSets=0;peers.push(this);}
  addTransceiver(){}
  createDataChannel(){return {binaryType:'arraybuffer'};}
  async createOffer(){return {type:'offer',sdp:'v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96'};}
  async setLocalDescription(offer){this.localDescription={...offer};}
  async setRemoteDescription(){this.remoteSets++;}
  async addIceCandidate(){this.iceAdded=(this.iceAdded||0)+1;}
  close(){this.connectionState='closed';}
}
async function mockFetch(url,options={}){
  const path=String(url);
  if(path.endsWith('/join')){
    joinAttempts++;
    if(rejectNextJoin){rejectNextJoin=false;return fail(429,'Demasiados intentos');}
    if(joinAttempts===1)return fail(503,'Wi-Fi temporalmente inaccesible');
    const body=JSON.parse(options.body);
    assert.equal(body.pin,'123456');
    if(joinAttempts===2)assert.equal(body.resumeToken,'b'.repeat(64),
      'the previous tab token must be presented for owned peer reclaim');
    return ok({token:'c'.repeat(64),peerId:'r'+'d'.repeat(24),
      iceServers:[],turnConfigured:true});
  }
  if(path.endsWith('/guest/leave')){oldLeavePosts++;return ok({ok:true});}
  if(path.endsWith('/guest/offer'))return ok({ok:true});
  if(path.endsWith('/guest/candidate'))return ok({ok:true});
  if(path.split('?')[0].endsWith('/guest/poll')){
    pollAttempts++;
    if(pollFailure)return fail(pollFailure,'Temporary signaling failure');
    if(holdNextPoll){
      holdNextPoll=false;retiredSignal=options.signal;
      return new Promise(resolve=>{heldPoll=resolve});
    }
    return ok({answer:'v=0\r\nm=video 9 UDP/TLS/RTP/SAVPF 96',
      candidates:[],error:''});
  }
  throw Error('Unexpected route '+path);
}
const document={
  hidden:false,getElementById:id=>elements.get(id),body:{classList:classes()},
  addEventListener:(key,fn)=>{callbacks[key]=fn},
  fullscreenElement:null,pictureInPictureEnabled:false
};
class MockMediaStream{
  constructor(){this.tracks=[];}
  getTracks(){return this.tracks.slice();}
  addTrack(track){this.tracks.push(track);}
  removeTrack(track){this.tracks=this.tracks.filter(item=>item!==track);}
}
const context=vm.createContext({
  MediaStream:MockMediaStream,
  document,location:{pathname:'/watch/'+room,hash:''},
  window:{screen:{},sessionStorage,addEventListener(){}},
  history:{replaceState(){}},URLSearchParams,RTCPeerConnection:Peer,
  fetch:mockFetch,AbortController,AbortSignal,atob,
  setInterval:()=>99,clearInterval:()=>{},
  setTimeout:(fn)=>{const id=++timerSeq;pendingTimers.set(id,fn);return id},
  clearTimeout:id=>pendingTimers.delete(id),
  addEventListener:(name,fn)=>{callbacks[name]=fn},
  queueMicrotask
});
const flush=async()=>{for(let n=0;n<10;n++)await new Promise(resolve=>setImmediate(resolve));};
vm.runInContext(source,context,{filename:'viewer.js'});
await flush();
assert.equal(joinAttempts,1,'the original tab should first attempt to auto-resume');
assert.equal(store.get(key),'123456','temporary 503 must not erase the PIN');
assert.equal(store.get(peerKey),'b'.repeat(64),'temporary 503 must not erase the peer token');
assert.equal(elements.get('gate').hidden,true,'transient outage should not flash login UI');
assert(pendingTimers.size>0,'temporary outage must schedule a bounded retry');
const retry=pendingTimers.entries().next().value;
pendingTimers.delete(retry[0]);retry[1]();
await flush();
assert.equal(joinAttempts,2,'LIVE was not rejoined after transient outage');
assert.equal(elements.get('stage').hidden,false,'receiver surface not restored');
assert.equal(store.get(peerKey),'c'.repeat(64),'successful join must rotate tab peer token');
assert.equal(peers.length,1,'one recovered WebRTC peer expected');

// A delayed poll from the OLD session must not apply SDP/ICE to the NEW peer.
holdNextPoll=true;
const oldPoll=vm.runInContext('poll()',context);
await flush();
assert(heldPoll,'the old response was not held');
vm.runInContext('disconnect(true,false,true)',context);
assert(retiredSignal.aborted,'obsolete poll HTTP request not aborted');
await flush();
await vm.runInContext('connect(true)',context);
await flush();
const newPeer=peers.at(-1);
assert.equal(newPeer.remoteSets,1,'new peer did not apply its own SDP');
heldPoll(ok({answer:'v=0 OLD SDP',candidates:[
  {data:btoa('candidate:old 1 UDP 1 127.0.0.1 54321 typ host'),mid:'0',line:0}],
  error:''}));
await oldPoll;
assert.equal(newPeer.remoteSets,1,'old poll overwrote the newer SDP');
assert.equal(newPeer.iceAdded||0,0,'old poll polluted newer ICE candidates');

// WebRTC can report ICE-connected while no video track/decoder ever arrived.
newPeer.connectionState='connected';
vm.runInContext('peerCreatedAt=Date.now()-30000;video.srcObject=null;',context);
await vm.runInContext('poll()',context);
await flush();
assert.equal(vm.runInContext('peer',context),null,
  'ICE connected without actual video should be recovered after grace period');
assert(pendingTimers.size>0,'missing video did not schedule a bounded retry');

// Explicit exit must win even against a pending auto-resume microtask.
vm.runInContext('lastRecoveryAt=0;maybeRecover()',context);
elements.get('disconnect').listeners.get('click')();
await flush();
assert.equal(joinAttempts,3,'a delayed automatic recovery reopened an explicitly closed tab');
assert.equal(store.has(key),false,'explicit exit did not clear the PIN');
assert.equal(store.has(peerKey),false,'explicit exit did not clear the peer token');
assert.equal(elements.get('stage').hidden,true,'explicit exit did not hide the stream');
// Manual reconnect used to await the old leave, then reopen after explicit exit.
elements.get('pin').value='123456';
await vm.runInContext('connect(false)',context);
const manual=elements.get('reconnect').listeners.get('click')();
elements.get('disconnect').listeners.get('click')();
await manual;await flush();
assert.equal(vm.runInContext('peer',context),null,'manual reconnect survived explicit exit');

// Audio activation may complete after exit or after another join.
let resumeAudio;
context.window.AudioContext=class{
  resume(){return new Promise(resolve=>{resumeAudio=resolve;});}
  close(){return Promise.resolve();}
};
const beforeAudio=peers.length;
const slowAudio=vm.runInContext('connect(false)',context);
await flush();
assert.equal(typeof resumeAudio,'function');
await slowAudio;
assert.equal(peers.length,beforeAudio+1,'blocked audio resume must not block WebRTC negotiation');
const peerBeforeExit=vm.runInContext('peer',context);assert(peerBeforeExit,'peer should exist before audio resumes');
elements.get('disconnect').listeners.get('click')();
resumeAudio();await flush();
assert.equal(peers.length,beforeAudio+1,'late audio resume allocated an orphan WebRTC peer');
assert.equal(vm.runInContext('peer',context),null,'late audio resume survived explicit exit');
// A real 429 must not be bypassed by focus/online/manual reconnect.
delete context.window.AudioContext;
store.set(key,'123456');elements.get('pin').value='123456';
vm.runInContext('suppressAutoResume=false;lastRecoveryAt=0',context);
rejectNextJoin=true;
await vm.runInContext('connect(true)',context);
const limitedAttempts=joinAttempts;
assert(vm.runInContext('retryNotBefore-Date.now()',context)>50000,'missing rate limit cooldown');
callbacks.focus();callbacks.online();callbacks.visibilitychange();
await vm.runInContext('connect(false)',context);await flush();
assert.equal(joinAttempts,limitedAttempts,'event or manual action bypassed rate limit');
vm.runInContext('retryNotBefore=Date.now()-1;lastRecoveryAt=0;maybeRecover()',context);
await flush();
assert.equal(joinAttempts,limitedAttempts+1,'recovery did not resume after cooldown');
// An audio activation that resolves after exit must not restart playback.
let lateAudio;
context.window.AudioContext=class{
  resume(){return new Promise(resolve=>{lateAudio=resolve;});}
  close(){return Promise.resolve();}
};
let played=0;
elements.get('video').play=async()=>{played++;};
const activate=elements.get('activate').listeners.get('click')();
await flush();
assert.equal(typeof lateAudio,'function','activation did not reach audio resume');
elements.get('disconnect').listeners.get('click')();
const afterExit=played;
lateAudio();await activate;await flush();
assert.equal(played,afterExit,'late audio activation played after exit');
assert.equal(vm.runInContext('soundRequested',context),false,'exit must reset audio preference');
elements.get('pin').value='123';
await vm.runInContext('connect(false)',context);
assert(elements.get('gateStatus').textContent.includes('PIN incorrecto'),'invalid PIN feedback must be visible outside hidden video');
assert.equal(elements.get('gateStatus').textContent,elements.get('status').textContent,'gate and stage diagnostics agree');
// A functioning stream is not torn down during a signaling outage, and polling backs off.
delete context.window.AudioContext; // Release the deliberately stalled audio fixture before the next connection.
elements.get('pin').value='123456';await vm.runInContext('connect(false)',context);
const livePeer=peers.at(-1);livePeer.connectionState='connected';
elements.get('video').srcObject={};elements.get('video').readyState=3;
pollFailure=503;await vm.runInContext('poll()',context);
const attemptsBefore=pollAttempts;
await vm.runInContext('poll()',context);
assert.equal(pollAttempts,attemptsBefore,'poll bypassed backoff');
assert.equal(vm.runInContext('peer',context),livePeer,'signaling failure destroyed working media');
pollFailure=0;vm.runInContext('nextPollAt=0',context);await vm.runInContext('poll()',context);
assert.equal(vm.runInContext('pollFailures',context),0,'successful poll did not reset backoff');
assert.equal(vm.runInContext('signalingBackoff(10,503)',context),8000);
assert.equal(vm.runInContext('signalingBackoff(1,429)',context),60000);
assert.equal(vm.runInContext('pcmVolume(.5)',context),.5);
assert.equal(vm.runInContext('pcmVolume(0)',context),0);
assert.equal(vm.runInContext('negotiationTimedOut("connecting",35000,true)',context),false);
assert.equal(vm.runInContext('negotiationTimedOut("connected",90000,false)',context),false);
livePeer.connectionState='connecting';
vm.runInContext('peerCreatedAt=Date.now()-36000',context);
await vm.runInContext('poll()',context);
assert.equal(vm.runInContext('peer',context),null,'stuck negotiation never recovered');
assert(pendingTimers.size>0,'watchdog failed to schedule recovery');
let fullscreenExits=0;
document.fullscreenElement=elements.get('stage');
document.exitFullscreen=async()=>{fullscreenExits++;document.fullscreenElement=null};
elements.get('disconnect').listeners.get('click')();
assert.equal(fullscreenExits,1,'leaving LIVE did not exit fullscreen');
// The gate can be submitted by keyboard; validation and error messages stay local.
assert.equal(vm.runInContext('joinMessage(409,false)',context),'La sala está completa. Pide al anfitrión que libere una plaza.');
assert(vm.runInContext('joinMessage(429,false)',context).includes('un minuto'));
elements.get('pin').value='123';
let prevented=0;elements.get('pin').listeners.get('keydown')({key:'Enter',isComposing:true,preventDefault(){prevented++}});
assert.equal(prevented,0,'IME composition must not submit the PIN');
elements.get('pin').listeners.get('keydown')({key:'Enter',isComposing:false,preventDefault(){prevented++}});
assert.equal(prevented,1,'Enter did not submit PIN');
assert.equal(elements.get('pin')['aria-invalid'],'true');
elements.get('pin').listeners.get('input')();
assert.equal(elements.get('pin')['aria-invalid'],'false');
elements.get('pin').value='123456';await vm.runInContext('connect(false)',context);
vm.runInContext('soundRequested=false;video.muted=true',context);
await elements.get('reconnect').listeners.get('click')();
assert.equal(elements.get('video').muted,true,'manual reconnect unmuted a muted stream');
assert.equal(elements.get('join').disabled,false,'join action remained locked after success');
elements.get('disconnect').listeners.get('click')();
// Track events from distinct streams must not replace the existing video.
elements.get('pin').value='123456';await vm.runInContext('connect(false)',context);
const trackPeer=peers.at(-1),oldTrackHandler=trackPeer.ontrack;
const videoTrack={id:'video-one',kind:'video',readyState:'live'};
const audioTrack={id:'audio-one',kind:'audio',readyState:'live'};
oldTrackHandler({track:videoTrack,streams:[{getTracks:()=>[videoTrack]}]});
const composite=elements.get('video').srcObject;
oldTrackHandler({track:audioTrack,streams:[{getTracks:()=>[audioTrack]}]});
oldTrackHandler({track:videoTrack,streams:[]});
assert.equal(elements.get('video').srcObject,composite);
assert.deepEqual(composite.getTracks().map(t=>t.id),['video-one','audio-one']);
videoTrack.readyState='ended';
oldTrackHandler({track:{id:'video-two',kind:'video',readyState:'live'},streams:[]});
assert.deepEqual(composite.getTracks().map(t=>t.id),['audio-one','video-two']);
elements.get('disconnect').listeners.get('click')();
assert.equal(trackPeer.ontrack,null);
assert.equal(trackPeer.onconnectionstatechange,null);
oldTrackHandler({track:videoTrack,streams:[]});
assert.equal(elements.get('video').srcObject,null,'stale media callback cannot restore closed video');
const attemptsBeforeUnsupportedBrowser=joinAttempts;
context.RTCPeerConnection=undefined;
elements.get('pin').value='123456';
await vm.runInContext('connect(false)',context);
assert.equal(joinAttempts,attemptsBeforeUnsupportedBrowser,'a browser without WebRTC must not claim a viewer slot');
assert.match(elements.get('gateStatus').textContent,/WebRTC/);
assert.equal(elements.get('gate').hidden,false);
console.log('PASS remote viewer: transient error recovery, owned peer resume, stale async isolation, negotiation watchdog, signaling backoff, accessible PIN and mute continuity');
