'use strict';
// Finite causal model: one old credential, two duplicate retries, one source switch,
// one network failure/recovery and one saturated LIVE lane. Not an OS/thread proof.
function verifyAdversarial(){
 const events=["expire","release-live","network-down","network-up","switch-source","old-end","old-control","retry-a","retry-b","overflow"];
 const dependencies={"network-up":["network-down"],"old-end":["switch-source"],"retry-a":["switch-source","network-up"],"retry-b":["switch-source","network-up"],"overflow":[]};
 const initial={mask:0,valid:true,liveSlots:3,network:true,source:1,revision:0,pos:0,seen:false,controlMutations:0};
 const explored=new Set();let edges=0,complete=0;
 const has=(s,e)=>!!(s.mask&(1<<events.indexOf(e)));
 function check(s,e,n,mutant){
   if(n.liveSlots<0||n.liveSlots>3)return "bounded-capacity";
   if(e==="old-control"&&!s.valid&&(n.revision!==s.revision||n.pos!==s.pos))return "expired-control";
   if(e==="old-end"&&(n.source!==s.source||n.revision!==s.revision))return "stale-end";
   if(e.startsWith("retry-")&&s.seen&&n.revision!==s.revision)return "duplicate-command";
   if(["network-down","network-up","release-live","overflow","expire"].includes(e)&&(n.revision!==s.revision||n.source!==s.source||n.pos!==s.pos))return "fault-isolation";
   if(e==="network-up"&&!n.network)return "recovery";
   return null;
 }
 function explore(mutant=""){
   const seen=new Set(),q=[{s:initial,t:[]}];let count=0,terminal=0;
   seen.add(JSON.stringify(initial));
   for(let i=0;i<q.length;i++){
     const {s,t}=q[i];if(s.mask===(1<<events.length)-1){terminal++;continue;}
     for(let j=0;j<events.length;j++){
       const e=events[j];if(has(s,e)||!(dependencies[e]||[]).every(d=>has(s,d)))continue;
       const n={...s,mask:s.mask|(1<<j)};
       switch(e){
         case "expire":n.valid=false;break;
         case "release-live":n.liveSlots=0;break;
         case "network-down":n.network=false;break;
         case "network-up":n.network=true;if(mutant==="reset")n.pos=0,n.revision=0;break;
         case "switch-source":n.source=2;n.pos=0;n.revision++;break;
         case "old-end":if(mutant==="stale")n.source++,n.revision++;break;
         case "old-control":if(s.valid||mutant==="expiry")n.pos=999,n.revision++;break;
         case "retry-a":case "retry-b":if(!s.seen||mutant==="duplicate")n.seen=true,n.pos=37,n.revision++,n.controlMutations++;break;
         case "overflow":if(mutant==="overload")n.liveSlots++;break;
       }
       count++;const failure=check(s,e,n,mutant);
       if(failure)return {failure,trace:[...t,e]};
       const k=JSON.stringify(n);if(!seen.has(k)){seen.add(k);q.push({s:n,t:[...t,e]});}
     }
   }
   return {states:seen.size,edges:count,terminalStates:terminal};
 }
 const baseline=explore();if(baseline.failure)throw Error(JSON.stringify(baseline));
 const mutations={};for(const m of ["reset","stale","expiry","duplicate","overload"]){mutations[m]=explore(m);if(!mutations[m].failure)throw Error("undetected "+m);}
 return {baseline,mutations};
}
console.log(JSON.stringify(verifyAdversarial(),null,2));
