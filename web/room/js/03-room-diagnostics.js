// @room-policy diagnosticAdvice (generated; edit web/room/presentation-policy.cjs)
// @room-policy createRoomDiagnosticsController (generated; edit web/room/diagnostics-controller.cjs)
const roomDiagnostics=createRoomDiagnosticsController({document,el,video,roomJson,token,setTextIfChanged,diagnosticAdvice,browserCapabilities,pausedNow,
 readContext:()=>({roomAuthorized,isHost,pageActive,pageEpoch,ownerKey,isYouTube,format,hls,realtimeOnline,measuredHalfRttMs,mediaPolicy,latencyPolicy,livePc,liveVideo,liveRtcStats,activeSourceId,lastRevision,mediaError,localEnded,localBlocked,mediaReady}),
 perfNow:()=>performance.now(),memoryBytes:()=>window.performance?.memory?.usedJSHeapSize});
function refreshDiagnostics(){return roomDiagnostics.refreshDiagnostics();}
function toggleDiagnostics(on){return roomDiagnostics.toggleDiagnostics(on);}
roomDiagnostics.bind();
const liveVideo=el('liveVideo');
