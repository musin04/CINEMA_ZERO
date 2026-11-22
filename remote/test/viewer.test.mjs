import assert from 'node:assert/strict';
import vm from 'node:vm';
import fs from 'node:fs';

const app=fs.readFileSync(new URL('../watch/viewer.js',import.meta.url),'utf8');
const elements=new Map();
for(const id of ['pin','join','disconnect','reconnect','activate','status','video','gate','actions','quality']){
  elements.set(id,{id,value:'',textContent:'',hidden:false,disabled:false,
    listeners:new Map(),addEventListener(type,fn){this.listeners.set(type,fn);},
    play:async()=>{},pause:()=>{}});
}
elements.get('pin').value='123456';
const callbacks={};
let candidatePosts=0,successfulCandidates=0,leavePosts=0,interval=null;
let instance;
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
  if(endpoint.endsWith('/join'))return ok({
    token:'a'.repeat(64),peerId:'r'+('b'.repeat(24)),iceServers:[],
    turnConfigured:true
  });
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
const ctx=vm.createContext({
  document:{getElementById:id=>elements.get(id)},
  location:{pathname:'/watch/'+'a'.repeat(40),hash:'#pin=123456'},
  history:{replaceState(){}},
  window:{},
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
await new Promise(resolve=>setImmediate(resolve));
assert.equal(candidatePosts,1,'first ICE candidate should fail once');
assert.equal(successfulCandidates,0,'failed ICE request incorrectly acknowledged');
assert(interval,'guest poll timer missing');
await interval();
assert.equal(candidatePosts,2,'ICE candidate not retried after poll');
assert.equal(successfulCandidates,1,'ICE retransmission did not succeed');
instance.connectionState='connected';
instance.onconnectionstatechange();
await new Promise(resolve=>setImmediate(resolve));
assert.match(elements.get('status').textContent,/TURN RELÉ/,'actual selected relay not shown');
elements.get('disconnect').listeners.get('click')();
await new Promise(resolve=>setImmediate(resolve));
assert.equal(leavePosts,1,'guest leave not delivered');
assert(elements.get('reconnect').listeners.has('click'),'reconnect button not bound');
assert.equal(elements.get('join').disabled,false,'join control stays disabled');
console.log('PASS browser remote ICE retries, selected TURN route and cleanup');
