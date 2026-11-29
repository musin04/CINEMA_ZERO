'use strict';
const fs=require('node:fs');
const vm=require('node:vm');
const assert=require('node:assert/strict');
const html=fs.readFileSync('app/src/main/assets/watch.html','utf8');
const begin=html.indexOf('function playLiveInternalPcm(raw){');
assert(begin>0,'PCM decoder missing');
const end=html.indexOf('\n}',begin)+2;
assert(end>begin,'PCM function end missing');
const src=html.slice(begin,end);
const scheduled=[];
const buffers=[];
const ctx={
 state:'running',currentTime:10,
 createBuffer(channels,frames,rate){
  assert.equal(channels,1);assert.equal(rate,48000);
  const samples=new Float32Array(frames);
  const result={duration:frames/rate,getChannelData:()=>samples};
  buffers.push(result);return result;
 },
 createBufferSource(){
  return {buffer:null,connect(destination){assert.equal(destination,'output')},
   start(when){scheduled.push(when)}};
 },
 destination:'output'
};
const sandbox={ctx,scheduled,buffers,liveVideo:{muted:false,volume:1}};
vm.createContext(sandbox);
vm.runInContext('let liveAudioCtx=ctx,liveAudioNextAt=0;'+src+';\n'+
 'function send(samples){const data=new ArrayBuffer(samples.length*2);'+
 ' const view=new DataView(data);samples.forEach((n,i)=>view.setInt16(i*2,n,true));'+
 ' playLiveInternalPcm(data);}\n'+
 'function nextAt(){return liveAudioNextAt;}\n',sandbox);
vm.runInContext('send([16384,-16384,0])',sandbox);
assert.equal(scheduled.length,1);
assert(Math.abs(buffers[0].getChannelData(0)[0]-0.5)<1e-6);
assert(Math.abs(buffers[0].getChannelData(0)[1]+0.5)<1e-6);
assert(scheduled[0]>=10.07&&scheduled[0]<=10.10);
vm.runInContext('send([8192])',sandbox);
assert(scheduled[1]>scheduled[0]);
const before=sandbox.scheduled.length;
vm.runInContext('playLiveInternalPcm(new ArrayBuffer(9000))',sandbox);
assert.equal(sandbox.scheduled.length,before,'oversize PCM frame accepted');
vm.runInContext('ctx.currentTime=40;send([1000])',sandbox);
assert(scheduled[2]>40&&scheduled[2]<40.3,'audio queue did not resync');
vm.runInContext('ctx.state="suspended";send([1000])',sandbox);
assert.equal(sandbox.scheduled.length,before+1,'suspended context played audio');
vm.runInContext('ctx.state="running";liveVideo.muted=true;send([1000])',sandbox);
assert.equal(scheduled.length,before+1,'muted receiver scheduled PCM');
vm.runInContext('liveVideo.muted=false;liveVideo.volume=0;send([1000])',sandbox);
assert.equal(scheduled.length,before+1,'zero volume scheduled PCM');
vm.runInContext('liveVideo.volume=.5;send([16384])',sandbox);
assert.equal(scheduled.length,before+2,'half-volume PCM not scheduled');
assert(Math.abs(buffers.at(-1).getChannelData(0)[0]-.25)<1e-6,'PCM ignores volume');
vm.runInContext('liveVideo.paused=true;send([1000])',sandbox);
assert.equal(scheduled.length,before+2,'paused local receiver played PCM');
// Burst traffic is capped at 250 ms, without rewinding the schedule.
vm.runInContext('liveVideo.paused=false;ctx.currentTime=50;for(let i=0;i<200;i++)send(Array(960).fill(1000))',sandbox);
assert(vm.runInContext('nextAt()',sandbox)<=50.25,'unbounded PCM backlog');
const burstCount=scheduled.length;
vm.runInContext('send(Array(960).fill(1000))',sandbox);
assert.equal(scheduled.length,burstCount,'burst must not rewind and overlap prior audio');
vm.runInContext('ctx.currentTime=51;send([1000])',sandbox);
assert.equal(scheduled.length,burstCount+1,'audio failed to recover after backlog drains');
console.log('PASS internal-audio.test.cjs: PCM16 decode, rate, bounds, timing, resync, suspension, mute and volume');
