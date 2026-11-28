'use strict';
const assert=require('node:assert/strict');
const {createRoomDiagnosticsController}=require('../web/room/diagnostics-controller.cjs');
async function run(){
 const nodes=new Map();
 function node(){return {textContent:'',hidden:false,children:[],setAttribute(k,v){this[k]=v;},replaceChildren(...children){this.children=children;}};}
 const el=id=>{if(!nodes.has(id))nodes.set(id,node());return nodes.get(id);};
 const document={hidden:false,createElement:node};
 let clock=10000,frames=100,requests=0,resolve;
 const video={videoWidth:1920,videoHeight:1080,currentTime:1,getVideoPlaybackQuality:()=>({totalVideoFrames:frames,droppedVideoFrames:2}),buffered:{length:1,start:()=>0,end:()=>3}};
 let ctx={roomAuthorized:true,isHost:true,pageActive:true,pageEpoch:1,ownerKey:'first',isYouTube:false,format:'mp4',hls:null,realtimeOnline:true,measuredHalfRttMs:4,mediaPolicy:{pressure:false},latencyPolicy:{pressure:false,mean:null},livePc:null,liveVideo:{},liveRtcStats:'—',activeSourceId:1,lastRevision:2,mediaError:null,localEnded:false,localBlocked:false,mediaReady:true};
 const controller=createRoomDiagnosticsController({document,el,video,readContext:()=>ctx,roomJson:async(url,options)=>{requests++;assert.equal(options.headers['X-Cinema-Owner'],ctx.ownerKey);return new Promise(r=>resolve=r);},token:'room',setTextIfChanged:(n,m)=>n.textContent=m,diagnosticAdvice:c=>String(c.reason),browserCapabilities:()=> 'fixture',pausedNow:()=>false,now:()=>clock,perfNow:()=>clock});
 const flush=()=>new Promise(r=>setImmediate(r));
 controller.bind();controller.refreshDiagnostics();assert.equal(requests,0);
 el('diagToggle').onclick();assert(controller.isOpen());assert.equal(requests,1);
 assert.equal(el('diagPanel').hidden,false);
 resolve({ok:true,data:{cause:{reason:'first-owner-secret'},counts:{a:2}}});await flush();
 clock+=1001;frames+=30;controller.refreshDiagnostics();
 const row=el('diagGrid').children[0];
 assert(el('diagGrid').children.some(n=>n.textContent.includes('FPS aproximados: 30')));
 clock+=1001;frames+=30;controller.refreshDiagnostics();
 assert.equal(el('diagGrid').children[0],row,'stable metric inventory must reuse its rows');
 assert(el('diagGrid').children.some(n=>n.textContent.includes('first-owner-secret')));
 clock+=5000;controller.refreshDiagnostics();assert.equal(requests,2);
 ctx={...ctx,pageEpoch:2,ownerKey:'second'};
 resolve({ok:true,data:{cause:{reason:'stale-owner-secret'}}});await flush();
 clock+=1001;controller.refreshDiagnostics();assert.equal(requests,3);
 assert(!el('diagGrid').children.some(n=>n.textContent.includes('owner-secret')),'old owner diagnostics leaked');
 resolve({ok:true,data:{cause:{reason:'new-owner'}}});await flush();
 ctx={...ctx,isHost:false};clock+=6000;controller.refreshDiagnostics();
 assert.equal(requests,3);assert(!el('diagGrid').children.some(n=>n.textContent.includes('Incidente del servidor')));
 document.hidden=true;ctx={...ctx,isHost:true};clock+=6000;controller.refreshDiagnostics();assert.equal(requests,3);
 el('diagClose').onclick();assert(!controller.isOpen());assert.equal(el('diagPanel').hidden,true);
 console.log('PASS isolated diagnostics controller: sampling, throttling, stable DOM, owner scope and visibility');
}
run().catch(e=>{console.error(e);process.exitCode=1;});
