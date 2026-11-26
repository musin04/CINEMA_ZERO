import assert from 'node:assert/strict';
import vm from 'node:vm';
import fs from 'node:fs';

const app=fs.readFileSync(new URL('../watch/viewer.js',import.meta.url),'utf8');
const elements=new Map();
function classes(){
  const set=new Set();
  return {add:v=>set.add(v),remove:v=>set.delete(v),contains:v=>set.has(v),
    toggle:(v,enabled)=>{if(enabled===undefined)enabled=!set.has(v);
      if(enabled)set.add(v);else set.delete(v);return enabled;}};
}
let doc,landscapeRequested='',pipRequested=false;
for(const id of ['pin','join','disconnect','reconnect','activate','status','video','stage',
 'exitScreen','fullscreen','landscape','rotate','fit','pip','streamInfo',
 'gate','actions','quality','remotePicture','remoteStream','remoteChat','remoteChatToggle','remoteFullChat','remoteChatClose','remoteChatForm','remoteChatText','remoteChatSend','remoteChatStatus','remoteChatFeed']){
  elements.set(id,{id,value:'',textContent:'',hidden:false,disabled:false,
    videoWidth:0,videoHeight:0,classList:classes(),
    style:{aspectRatio:'',values:{},setProperty(name,value){this.values[name]=value;}},
    listeners:new Map(),addEventListener(type,fn){this.listeners.set(type,fn);},
    setAttribute(name,value){this[name]=value;},
    appendChild(node){node.parentNode=this;return node;},
    replaceChildren(){},
    getBoundingClientRect(){return {width:800,height:450}},
    async requestFullscreen(){doc.fullscreenElement=this;},
    async requestPictureInPicture(){pipRequested=true;doc.pictureInPictureElement=this;},
    play:async()=>{},pause:()=>{}});
}
elements.get('pin').value='123456';
elements.get('remoteChat').hidden=true;
elements.get('remoteChat').parentNode=elements.get('remoteStream');
const callbacks={};
let candidatePosts=0,successfulCandidates=0,leavePosts=0,joinPosts=0,interval=null;
let instance;
const tabMemory=new Map();
const sessionStorage={
  getItem:key=>tabMemory.get(key)||null,
  setItem:(key,value)=>tabMemory.set(key,String(value)),
  removeItem:key=>tabMemory.delete(key)
};
class FakePeer{
  constructor(){instance=this;this.connectionState='connecting';}
  addTransceiver(){}
  createDataChannel(){return {binaryType:'arraybuffer'};}
  async createOffer(){return {type:'offer',sdp:'v=0\r\nm=video 9 RTP/SAVPF 96'};}
  async setLocalDescription(){
    queueMicrotask(()=>this.onicecandidate({candidate:{
      candidate:'candidate:123 1 udp 123 203.0.113.9 5000 typ srflx',
      sdpMid:'0',sdpMLineIndex:0
    }}));
  }
  async setRemoteDescription(){}
  async addIceCandidate(){}
  getStats(){
    return Promise.resolve(new Map([
      ['transport',{type:'transport',selectedCandidatePairId:'pair'}],
      ['pair',{type:'candidate-pair',selected:true,state:'succeeded',localCandidateId:'relay'}],
      ['relay',{type:'local-candidate',candidateType:'relay'}]
    ]));
  }
  close(){this.connectionState='closed';}
}
async function fetchMock(url,opts={}){
  const endpoint=String(url).split('/api/rooms/').pop();
  const method=opts.method||'GET';
  const ok=data=>({ok:true,status:200,json:async()=>data});
  if(endpoint.endsWith('/join')){joinPosts++;return ok({
    token:'a'.repeat(64),peerId:'r'+('b'.repeat(24)),iceServers:[],
    turnConfigured:true
  });}
  if(endpoint.endsWith('/guest/offer'))return ok({ok:true});
  if(endpoint.endsWith('/guest/candidate')){
    candidatePosts++;
    if(candidatePosts===1){
      return {ok:false,status:503,json:async()=>({error:'Temporary offline'})};
    }
    successfulCandidates++;return ok({ok:true});
  }
  if(endpoint.endsWith('/guest/poll'))return ok({
    answer:'v=0\r\nm=video 9 RTP/SAVPF 96',candidates:[],error:''
  });
  if(endpoint.endsWith('/guest/leave')){leavePosts++;return ok({ok:true});}
  throw Error('Unexpected request '+method+' '+url);
}
doc={
  getElementById:id=>elements.get(id),fullscreenElement:null,pictureInPictureEnabled:true,
  body:{classList:classes()},
  addEventListener:(name,fn)=>{callbacks[name]=fn;},
  async exitFullscreen(){this.fullscreenElement=null;},
  async exitPictureInPicture(){this.pictureInPictureElement=null;}
};
const ctx=vm.createContext({
  document:doc,
  location:{pathname:'/watch/'+'a'.repeat(40),hash:'#pin=123456'},
  history:{replaceState(){}},
  window:{screen:{orientation:{async lock(mode){landscapeRequested=mode;}}},addEventListener(){},sessionStorage},
  URLSearchParams,
  RTCPeerConnection:FakePeer,
  fetch:fetchMock,
  AbortSignal,
  atob,
  setInterval:fn=>{interval=fn;return 1},
  clearInterval:()=>{interval=null},
  addEventListener:(event,fn)=>{callbacks[event]=fn},
  queueMicrotask
});
vm.runInContext(app,ctx,{filename:'viewer.js'});
assert.equal(elements.get('pin').value,'123456','fragment PIN not populated');
assert.equal(ctx.location.hash,'#pin=123456'); // replaceState stub only
const click=elements.get('join').listeners.get('click');
assert(click);
await click();
assert.equal(elements.get('stage').hidden,false,
  'the video must become visible after a successful private join');
assert.equal(elements.get('gate').hidden,true,
  'the PIN form must disappear once authenticated');
const tabKey='cz_remote_pin_'+'a'.repeat(40);
assert.equal(tabMemory.get(tabKey),'123456',
  'an authenticated viewer must remember the PIN only in sessionStorage');
await new Promise(resolve=>setImmediate(resolve));
assert(candidatePosts>=2,'ICE candidate was not retried after the first 503');
assert.equal(successfulCandidates,1,'ICE retry must eventually succeed exactly once');
assert(interval,'guest poll timer missing');
await interval();
assert.equal(successfulCandidates,1,'already-acked ICE candidate transmitted twice');
instance.connectionState='connected';
instance.onconnectionstatechange();
await new Promise(resolve=>setImmediate(resolve));
assert.match(elements.get('status').textContent,/TURN RELÉ/,'actual selected relay not shown');
// Real video resizes must recalculate aspect without reestablishing RTC.
elements.get('video').videoWidth=1920;
elements.get('video').videoHeight=1080;
instance.ontrack({streams:[{id:'stream-landscape'}]});
elements.get('video').listeners.get('resize')();
assert.equal(elements.get('stage').style.aspectRatio,'1920/1080',
  'landscape stream ratio not reflected in viewer');
assert.match(elements.get('streamInfo').textContent,/Horizontal/,
  'landscape orientation label missing');
await elements.get('landscape').listeners.get('click')();
assert.equal(landscapeRequested,'landscape','landscape orientation lock not attempted');
assert.equal(doc.fullscreenElement,elements.get('stage'),'fullscreen not requested');
const originalPeer=instance,originalJoins=joinPosts,originalLeaves=leavePosts;
elements.get('remoteChatText').value='Borrador';
elements.get('remoteFullChat').listeners.get('click')();
assert.equal(doc.fullscreenElement,elements.get('stage'),'chat left fullscreen');
assert(elements.get('stage').classList.contains('chat-immersive'),'chat not docked');
assert.equal(elements.get('remoteChat').parentNode,elements.get('stage'),'panel outside fullscreen root');
elements.get('remoteChatClose').listeners.get('click')();
assert(!elements.get('stage').classList.contains('chat-immersive'),'video width not restored');
assert.equal(elements.get('remoteChat').parentNode,elements.get('remoteStream'),'panel not restored');
assert.equal(elements.get('remoteChatText').value,'Borrador','draft lost');
assert.equal(instance,originalPeer,'chat replaced RTC peer');
assert.equal(joinPosts,originalJoins,'chat caused new join');
assert.equal(leavePosts,originalLeaves,'chat caused leave');
elements.get('remoteFullChat').listeners.get('click')();
elements.get('rotate').listeners.get('click')();
assert.equal(elements.get('stage').style.aspectRatio,'1080/1920',
  'rotated video ratio did not swap');
assert(elements.get('stage').classList.contains('manual-rotate'),'manual rotate class not activated');
assert.match(elements.get('streamInfo').textContent,/Vertical.*90°/,
  'manually rotated portrait indicator missing');
elements.get('fit').listeners.get('click')();
assert(elements.get('stage').classList.contains('cover'),'fit-to-cover option not applied');
await elements.get('pip').listeners.get('click')();
assert(pipRequested,'picture-in-picture action did not call browser API');
await elements.get('exitScreen').listeners.get('click')();
assert.equal(doc.fullscreenElement,null,'fullscreen exit did not release browser mode');
assert.equal(elements.get('remoteChat').parentNode,elements.get('remoteStream'),'fullscreen exit did not restore chat');
assert(!elements.get('stage').classList.contains('chat-immersive'),'fullscreen exit retained immersive grid');
// Android app switching only changes visibility; it must NOT close a healthy peer.
doc.hidden=true;
callbacks.visibilitychange();
assert.equal(leavePosts,0,'backgrounding must not disconnect LIVE');
doc.hidden=false;
callbacks.visibilitychange();
assert.equal(leavePosts,0,'foregrounding must reuse the healthy connection');
// Browser refresh / BFCache releases ONLY this receiver, not host LIVE.
callbacks.pagehide();
await new Promise(resolve=>setImmediate(resolve));
assert.equal(leavePosts,1,'pagehide must release the old peer slot');
assert.equal(tabMemory.get(tabKey),'123456','tab access must survive pagehide');
callbacks.pageshow({persisted:true});
await new Promise(resolve=>setImmediate(resolve));
await new Promise(resolve=>setImmediate(resolve));
assert.equal(elements.get('stage').hidden,false,'BFCache return must restore LIVE');
assert.equal(elements.get('gate').hidden,true,'return must not flash the login form');
assert.equal(joinPosts,2,'one new authorized WebRTC join expected after BFCache');
assert.equal(elements.get('video').muted,true,'automatic recovery must start muted');
await elements.get('activate').listeners.get('click')();
assert.equal(elements.get('video').muted,false,'sound requires a deliberate gesture');
elements.get('disconnect').listeners.get('click')();
await new Promise(resolve=>setImmediate(resolve));
assert.equal(leavePosts,2,'guest leave not delivered after explicit exit');
assert.equal(tabMemory.has(tabKey),false,
  'explicit exit must forget tab access so another visit asks for the PIN');
assert.equal(elements.get('stage').hidden,true,
  'the video should hide again after disconnect');
assert.equal(elements.get('gate').hidden,false,
  'the PIN form should be immediately visible after disconnect');
assert(elements.get('reconnect').listeners.has('click'),'reconnect button not bound');
assert.equal(elements.get('join').disabled,false,'join control stays disabled');
console.log('PASS browser remote ICE retries, selected TURN route and cleanup');
