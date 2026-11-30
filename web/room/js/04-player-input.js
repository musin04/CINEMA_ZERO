// @room-policy seekGestureCurrent (generated; edit web/room/presentation-policy.cjs)
// @room-policy createSeekController (generated; edit web/room/seek-controller.cjs)
function seekContext(){
 return {page:pageEpoch,decoder:sourceGeneration,source:activeSourceId,epoch:activeSourceEpoch,generation:lastState?.stateGeneration};
}
seekController=createSeekController({
 thumb:seek,hint:el('cinemaTimePreview'),elapsed:el('elapsed'),readContext:seekContext,
 allowed:()=>pageActive&&roomControlsAllowed()&&!seek.disabled&&mediaReady&&!liveNow(),
 isCurrent:seekGestureCurrent,clearTimer:()=>cinemaClearTimer(),scheduleHide:()=>cinemaScheduleHide(),
 updateProgress:()=>updateProgress(),poll:force=>poll(force),command:(verb,value)=>command(verb,value),
 stamp,paintProgress:(pos,d)=>paintCinemaProgress(pos,d),duration:()=>durationNow(),setText:setTextIfChanged,delay:(fn,ms)=>setTimeout(fn,ms)
});
seekController.bind();

