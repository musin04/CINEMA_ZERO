'use strict';
// Pure deterministic policies, used by the generated LAN viewer and directly tested.
function adaptiveMediaStep(previous,sample){
 const n={...previous};
 const buffer=Number.isFinite(sample.buffer)&&sample.buffer>=0?sample.buffer:null;
 const drops=Number.isFinite(sample.drops)&&sample.drops>=0&&sample.drops<=1?sample.drops:null;
 const elapsed=Number.isFinite(sample.elapsed)&&sample.elapsed>=1&&sample.elapsed<=5?sample.elapsed:null;
 const slope=buffer!==null&&Number.isFinite(previous.buffer)&&elapsed!==null?
  (buffer-previous.buffer)/elapsed:null;
 n.buffer=buffer;
 const projected=slope!==null&&slope<0?buffer+slope*4:buffer;
 const risk=(buffer!==null&&buffer<2)||(projected!==null&&projected<2&&slope!==null&&slope<-.25)||
  (drops!==null&&drops>.10);
 const healthy=buffer!==null&&buffer>=8&&!(slope!==null&&slope<-.25)&&(drops===null||drops<.025);
 n.bad=risk?Math.min(2,n.bad+1):0;
 n.good=healthy?Math.min(6,n.good+1):0;
 if(n.bad>=2){
  n.pressure=true;n.good=0;n.bad=0;
  if(Number.isInteger(sample.level)&&sample.level>=0&&sample.level<sample.levels&&sample.levels>1){
   const base=n.cap<0?sample.level:Math.min(n.cap,sample.level);
   n.cap=Math.max(0,base-1);
  }
 }else if(n.good>=6){
  n.pressure=false;n.bad=0;n.good=0;
  if(n.cap>=0)n.cap=n.cap+1>=sample.levels-1?-1:n.cap+1;
 }
 return n;
}

function adaptivePollDelay(failures){
 return Math.min(4800,1200*2**Math.min(2,Math.max(0,failures)));
}

function adaptiveLatencyStep(previous,rtt){
 if(!Number.isFinite(rtt)||rtt<0||rtt>30000)return previous;
 const mean=previous.mean===null?rtt:previous.mean*.8+rtt*.2;
 const jitter=previous.mean===null?0:previous.jitter*.75+Math.abs(rtt-previous.mean)*.25;
 const stressed=mean+jitter*2>650;
 const calm=mean+jitter*2<250;
 const bad=stressed?Math.min(3,previous.bad+1):0;
 const good=calm?Math.min(5,previous.good+1):0;
 return {mean,jitter,bad,good,pressure:bad>=3||(previous.pressure&&good<5)};
}

module.exports={adaptiveMediaStep,adaptivePollDelay,adaptiveLatencyStep};
