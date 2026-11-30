'use strict';
// Pure room presentation and authorization-context policies. No DOM, network or room credentials.
// Generated inline by quality/watch-modules.cjs to preserve the single-response LAN viewer.
function momentTime(seconds){
 const value=Math.floor(seconds),h=Math.floor(value/3600),m=Math.floor(value/60)%60,s=value%60;
 return (h?h+':':'')+String(m).padStart(2,'0')+':'+String(s).padStart(2,'0');
}

function imperialPins(events,sourceId,duration){
 if(!Number.isFinite(duration)||duration<=0||!Number.isSafeInteger(sourceId))return [];
 const positions=new Set();
 for(const event of (Array.isArray(events)?events:[])){if(event?.kind==='moment'&&event.sourceId===sourceId&&Number.isSafeInteger(event.positionSeconds)&&event.positionSeconds>=0&&event.positionSeconds<=duration)positions.add(event.positionSeconds);}
 return [...positions].sort((a,b)=>a-b).slice(0,24).map(t=>({time:t,percent:t/duration*100}));
}

function canMarkMoment(shared){
 return !!(shared?.social?.enabled!==false&&Number.isSafeInteger(shared?.sourceEpoch)&&shared.sourceEpoch>0&&['mp4','webm','mkv','ts','youtube'].includes(shared?.source?.format));
}

function chatIsNearBottom(metrics){
 return Math.max(0,Number(metrics.scrollHeight)||0)-Math.max(0,Number(metrics.clientHeight)||0)-Math.max(0,Number(metrics.scrollTop)||0)<=36;
}

function chatScrollTarget({nearBottom,previousTop,height,clientHeight,anchorBefore,anchorAfter}){
 const max=Math.max(0,height-clientHeight);
 const target=nearBottom?height:Number.isFinite(anchorBefore)&&Number.isFinite(anchorAfter)?previousTop+anchorAfter-anchorBefore:previousTop;
 return Math.max(0,Math.min(max,Number.isFinite(target)?target:0));
}

function accessMessage(status){
 if(status===400||status===403)return 'Comprueba el código de la sala. Si has hecho varios intentos, espera un momento.';
 if(status===404||status===410)return 'Esta sala ya no está disponible. Pide una nueva invitación.';
 if(status===429)return 'Demasiados intentos. Espera un momento antes de volver a entrar.';
 return 'No se pudo contactar con el anfitrión. Comprueba tu conexión e inténtalo de nuevo.';
}

function controlSourceContext(state){
 const id=state?.source?.id,epoch=state?.sourceEpoch,generation=state?.stateGeneration;
 if(![id,epoch,generation].every(n=>Number.isSafeInteger(n)&&n>0))return null;
 return {controlSource:String(id),controlEpoch:String(epoch),controlGeneration:String(generation)};
}

module.exports={momentTime,imperialPins,canMarkMoment,chatIsNearBottom,chatScrollTarget,accessMessage,controlSourceContext};
