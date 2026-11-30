'use strict';
function createSeekController(deps){
 const {thumb,hint,elapsed,readContext,allowed,isCurrent,clearTimer,scheduleHide,updateProgress,poll,command,stamp,paintProgress,duration,setText,delay}=deps;
 let gesture=null,dragging=false;
 function reset(){gesture=null;dragging=false;hint.hidden=true;}
 function begin(){
  if(!allowed())return;
  gesture=readContext();dragging=true;clearTimer();
 }
 function finish(commit){
  const previous=gesture,value=Number(thumb.value);
  reset();
  if(commit){
   if(!allowed()||!isCurrent(previous,readContext())||!Number.isFinite(value)){
    poll(true);updateProgress();
   }else command('seek',value);
  }else updateProgress();
  scheduleHide();
 }
 function invalidateStale(){
  if(dragging&&gesture&&!isCurrent(gesture,readContext()))dragging=false;
 }
 function bind(){
  thumb.onpointerdown=begin;
  thumb.oninput=()=>{
   if(!gesture)begin();
   if(!isCurrent(gesture,readContext())){dragging=false;updateProgress();return;}
   dragging=true;clearTimer();
   const pos=Number(thumb.value),d=duration();
   elapsed.textContent=stamp(pos);paintProgress(pos,d);
   if(Number.isFinite(d)&&d>0){
    hint.hidden=false;setText(hint,stamp(pos));
    hint.style.setProperty('--preview-position',(Math.max(0,Math.min(1,pos/d))*100)+'%');
   }
  };
  thumb.onpointercancel=()=>finish(false);
  thumb.onpointerup=()=>{
   const previous=gesture;
   delay(()=>{if(previous&&gesture===previous)finish(false)},0);
  };
  thumb.onchange=()=>finish(true);
 }
 return {bind,reset,invalidateStale,isDragging:()=>dragging};
}
module.exports={createSeekController};
