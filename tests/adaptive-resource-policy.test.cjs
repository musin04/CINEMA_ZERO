'use strict';
const fs=require('node:fs');
const path=require('node:path');
function verifyAdaptive(source){
 const extract=name=>{
  const start=source.indexOf("function "+name+"("),end=source.indexOf("\n}",start);
  if(start<0||end<0)throw Error("Missing "+name);
  return source.slice(start,end+2);
 };
 const {adaptiveMediaStep:media,adaptiveLatencyStep:latency,adaptivePollDelay:delay}=new Function(
  ["adaptiveMediaStep","adaptiveLatencyStep","adaptivePollDelay"].map(extract).join("\n")+
  "\nreturn {adaptiveMediaStep,adaptiveLatencyStep,adaptivePollDelay};")();
 let checks=0;
 const check=(condition,label)=>{checks++;if(!condition)throw Error(label)};
 const initial=()=>({buffer:null,bad:0,good:0,cap:-1,pressure:false});
 const network=()=>({mean:null,jitter:0,bad:0,good:0,pressure:false});
 const sample=(buffer,drops=0,level=4,levels=5)=>({buffer,drops,level,levels,elapsed:2});
 let s=initial();
 s=media(s,sample(9));s=media(s,sample(6));s=media(s,sample(4));
 check(s.pressure&&s.cap===3,"falling buffer triggers before depletion");
 for(let i=0;i<5;i++)s=media(s,sample(12));
 check(s.cap===3,"five healthy samples do not raise cap");
 s=media(s,sample(12));check(s.cap===-1&&!s.pressure,"slow recovery releases full cap at highest level");
 s=initial();s=media(s,sample(12,.3));check(!s.pressure,"one dropped frame burst ignored");
 s=media(s,sample(12,.3));check(s.pressure&&s.cap===3,"persistent decoder drops reduce cap");
 for(let i=0;i<40;i++)s=media(s,sample(0,.4));
 check(s.cap===0,"cap bounded at lowest level");
 for(let i=0;i<24;i++)s=media(s,sample(15,0));
 check(s.cap===-1&&!s.pressure,"stepwise quality recovery");
 s=initial();for(let i=0;i<100;i++)s=media(s,sample(null,null,-1,0));
 check(!s.pressure&&s.cap===-1,"missing measurements do not invent pressure");
 let n=network();n=latency(n,20);n=latency(n,1200);
 check(!n.pressure,"single RTT spike ignored");
 for(let i=0;i<8;i++)n=latency(n,1200);
 check(n.pressure,"persistent high RTT and jitter detected");
 for(let i=0;i<60;i++)n=latency(n,20);
 check(!n.pressure,"network adaptation recovers");
 check(latency(n,NaN)===n,"invalid RTT ignored");
 check([0,1,2,3,99].map(delay).join(",")==="1200,2400,4800,4800,4800","bounded retry backoff");
 // Fixed seed reproducibility; each trajectory mixes stalls, missing data,
 // decoder overload and healthy intervals.
 let seed=0xC1A0;const rand=()=>{seed=(Math.imul(seed,1664525)+1013904223)>>>0;return seed/4294967296;};
 let count=0;
 for(let path=0;path<128;path++){
  s=initial();n=network();
  const levels=2+Math.floor(rand()*7);
  for(let step=0;step<256;step++){
   const before=s;
   const x=sample(rand()<.1?null:rand()*20,rand()<.1?null:rand()*.25,Math.floor(rand()*levels),levels);
   s=media(s,x);n=latency(n,rand()*2000);count++;
   check(Number.isInteger(s.cap)&&s.cap>=-1&&s.cap<levels,"quality cap stays bounded");
   check(s.bad>=0&&s.bad<=2&&s.good>=0&&s.good<=6,"bounded counters");
   check(s.cap===before.cap||s.cap<before.cap||before.cap===-1||s.cap===-1||s.cap===before.cap+1,"no multi-level upward jumps");
   check(Number.isFinite(n.mean)&&Number.isFinite(n.jitter)&&n.jitter>=0,"finite latency estimates");
  }
 }
 return {checks,trajectories:128,samples:count};
}
console.log(JSON.stringify(verifyAdaptive(fs.readFileSync(path.join(__dirname,'../app/src/main/assets/watch.html'),'utf8'))));
