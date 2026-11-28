'use strict';
const fs=require('node:fs'),assert=require('node:assert/strict');
const source=fs.readFileSync('app/src/main/assets/watch.html','utf8');
const extract=name=>{
 const start=source.indexOf('function '+name+'('),end=source.indexOf('\n}',start);
 assert(start>=0&&end>start);return source.slice(start,end+2);
};
const {compassStatus,compassStall}=new Function(extract('compassStatus')+'\n'+extract('compassStall')+'\nreturn {compassStatus,compassStall}')();
const ready={authorized:true,fresh:true,ready:true,playing:true};
for(const [input,expected] of [
 [{},'access'],[{...ready,fresh:false},'connection'],[{...ready,error:true},'source'],
 [{...ready,companion:true},'companion'],[{...ready,blocked:true},'activate'],
 [{...ready,ready:false},'loading'],[{...ready,stalled:true},'stall'],
 [{...ready,pressure:true},'adaptive'],[ready,'ready']
])assert.equal(compassStatus(input).state,expected);
let s={source:null,position:null,since:null,lastAttempt:null};
const sample=(now,position=10,active=true,source='1')=>({now,position,active,source});
s=compassStall(s,sample(0));s=compassStall(s,sample(7999));assert(!s.recover);
s=compassStall(s,sample(8000));assert(s.recover&&s.stalled);
s=compassStall(s,sample(9000));assert(!s.recover);
s=compassStall(s,sample(38000));assert(s.recover);
s=compassStall(s,sample(39000,11));assert(!s.stalled);
s=compassStall(s,sample(47000,11,false));assert(!s.stalled&&!s.recover);
s=compassStall(s,sample(80000,11,true,'2'));assert(!s.stalled);
s=compassStall(s,sample(90000,NaN));assert(!s.stalled);
for(const id of ['cinemaCompass','compassState','compassAdvice','compassRepair','compassCompanion','compassTransport'])
 assert.equal((source.match(new RegExp('id="'+id+'"','g'))||[]).length,1,id+' unique');
const {compassRecoveryPlan,compassFresh,canMarkMoment}=new Function([extract('compassRecoveryPlan'),extract('compassFresh'),extract('canMarkMoment')].join('\n')+'\nreturn {compassRecoveryPlan,compassFresh,canMarkMoment}')();
const stalled={fresh:true,active:true,stalled:true,recover:true,source:'1/1',format:'mp4'};
assert.equal(compassRecoveryPlan(stalled),'check');
assert.equal(compassRecoveryPlan({...stalled,checked:'1/1'}),'reload');
assert.equal(compassRecoveryPlan({...stalled,checked:'1/1',reloaded:'1/1'}),'check');
assert.equal(compassRecoveryPlan({...stalled,checked:'1/1',format:'hls'}),'check');
for(const key of ['fresh','active','stalled','recover'])assert.equal(compassRecoveryPlan({...stalled,[key]:false}),'none');
assert(compassFresh(0,12000));assert(!compassFresh(null,0));assert(!compassFresh(0,12001));assert(!compassFresh(100,99));
assert(canMarkMoment({sourceEpoch:1,source:{format:'mp4'},social:{enabled:true}}));
assert(!canMarkMoment({sourceEpoch:1,source:{format:'hls'}}));
assert(!canMarkMoment({sourceEpoch:1,source:{format:'mp4'},social:{enabled:false}}));
assert(source.includes('switchSource(lastState.source,true)'));
assert(source.includes('lastState?.guestControls===true'));
assert(source.includes("el('socialText').value===draft"));
assert(source.includes("if(epoch===pageEpoch)socialSending=false"));
const handoff=source.slice(source.indexOf("if(el('compassCompanion'))el('compassCompanion').onclick"),source.indexOf('function momentTime'));
assert(handoff.includes('&view=companion')&&!handoff.includes('ownerKey'));
assert(source.includes("window.addEventListener('online'"));
assert(source.includes('chatScrollTarget({nearBottom,previousTop:'));
assert(source.includes('surviving.has(row.getAttribute'));
assert(source.includes('chatFingerprint!==chatKey'));
console.log('PASS Cinema Compass: readiness, bounded stall recovery, source isolation, guest-only handoff, chat scroll');
