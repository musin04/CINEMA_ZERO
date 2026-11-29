'use strict';
// Pure deterministic policies, used by the generated LAN viewer and directly tested.
function compassStatus(s){
 if(!s.authorized)return {state:'access',title:'Acceso pendiente',advice:'Entra con el PIN privado de la sala.'};
 if(!s.fresh)return {state:'connection',title:'Recuperando conexión',advice:'Comprueba que ambos dispositivos pueden comunicarse por la misma red. No hace falta cerrar la sala.'};
 if(s.error)return {state:'source',title:'Fuente no disponible',advice:'Comprueba el archivo o enlace y la compatibilidad del dispositivo.'};
 if(s.companion)return {state:'companion',title:'Segunda pantalla',advice:'Chat y cola disponibles sin reproducir otra copia del vídeo.'};
 if(s.blocked)return {state:'activate',title:'Activación necesaria',advice:'Toca Activar para permitir la reproducción en este dispositivo.'};
 if(!s.ready)return {state:'loading',title:'Preparando vídeo',advice:'Esperando al reproductor. Si no avanza, comprueba la fuente.'};
 if(s.stalled)return {state:'stall',title:'Imagen sin avance',advice:'Se está comprobando la sincronización local. No se pausa ni cambia el vídeo del grupo.'};
 if(s.pressure)return {state:'adaptive',title:'Calidad adaptativa',advice:'Se ha detectado presión de red o del decodificador. Cinema Pro ajusta la calidad cuando la fuente lo permite.'};
 return {state:'ready',title:'Sala conectada',advice:s.playing?'Reproducción solicitada; la conexión está confirmada.':'Sala preparada o en pausa.'};
}

function compassStall(previous,s){
 const valid=s.active&&Number.isFinite(s.now)&&Number.isFinite(s.position)&&s.position>=0;
 if(!valid)return {source:null,position:null,since:null,lastAttempt:previous.lastAttempt,stalled:false,recover:false};
 if(previous.source!==s.source||!Number.isFinite(previous.position)||s.now<previous.since||Math.abs(s.position-previous.position)>.12)
  return {source:s.source,position:s.position,since:s.now,lastAttempt:previous.lastAttempt,stalled:false,recover:false};
 const stalled=s.now-previous.since>=8000;
 const recover=stalled&&(!Number.isFinite(previous.lastAttempt)||s.now-previous.lastAttempt>=30000);
 return {...previous,stalled,recover,lastAttempt:recover?s.now:previous.lastAttempt};
}

function compassRecoveryPlan(s){
 if(!s.fresh||!s.active||!s.stalled||!s.recover||!s.source)return 'none';
 if(s.checked!==s.source)return 'check';
 if(s.reloaded===s.source||!['mp4','webm'].includes(s.format))return 'check';
 return 'reload';
}

function compassFresh(at,now){
 return Number.isFinite(at)&&Number.isFinite(now)&&now>=at&&now-at<=12000;
}

function canRetryLocalSource(s){
 return !!(s.authorized&&s.active&&s.player&&s.error&&!s.ended&&s.fresh&&Number.isSafeInteger(s.id)&&s.id===s.source?.id&&Number.isSafeInteger(s.epoch)&&s.epoch===s.sourceEpoch&&['mp4','webm','hls','dash','youtube'].includes(s.format));
}

module.exports={compassStatus,compassStall,compassRecoveryPlan,compassFresh,canRetryLocalSource};
