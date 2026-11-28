// @room-policy seekGestureCurrent (generated; edit web/room/presentation-policy.cjs)
function seekGestureCurrent(gesture,current){
 return !!gesture&&!!current&&['page','decoder','source','epoch','generation'].every(key=>Object.is(gesture[key],current[key]));
}
function seekContext(){
 return {page:pageEpoch,decoder:sourceGeneration,source:activeSourceId,epoch:activeSourceEpoch,generation:lastState?.stateGeneration};
}
function beginSeekGesture(){
 if(!pageActive||!roomControlsAllowed()||seek.disabled||!mediaReady||liveNow())return;
 seekGesture=seekContext();dragging=true;cinemaClearTimer();
}
function finishSeekGesture(commit){
 const gesture=seekGesture;const value=Number(seek.value);
 seekGesture=null;dragging=false;el('cinemaTimePreview').hidden=true;
 if(commit){
  if(!pageActive||!roomControlsAllowed()||!seekGestureCurrent(gesture,seekContext())||liveNow()||!mediaReady||!Number.isFinite(value)){
   poll(true);updateProgress();
  }else command('seek',value);
 }else updateProgress();
 cinemaScheduleHide();
}
seek.onpointerdown=beginSeekGesture;
seek.oninput=()=>{
 if(!seekGesture)beginSeekGesture();
 if(!seekGestureCurrent(seekGesture,seekContext())){dragging=false;updateProgress();return;}
 dragging=true;cinemaClearTimer();
 el('elapsed').textContent=stamp(Number(seek.value));paintCinemaProgress(Number(seek.value),durationNow());
 const d=durationNow(),pos=Number(seek.value),hint=el('cinemaTimePreview');
 if(Number.isFinite(d)&&d>0){hint.hidden=false;setTextIfChanged(hint,stamp(pos));hint.style.setProperty('--preview-position',(Math.max(0,Math.min(1,pos/d))*100)+'%')}
};
seek.onpointercancel=()=>finishSeekGesture(false);
seek.onpointerup=()=>{
 // Some browsers do not emit change when the thumb has not moved.
 const gesture=seekGesture;
 setTimeout(()=>{if(gesture&&seekGesture===gesture)finishSeekGesture(false)},0);
};
seek.onchange=()=>finishSeekGesture(true);

