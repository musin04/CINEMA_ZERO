'use strict';
// Importable presentation policies shared with the single-response LAN viewer.
function guestInvitation(origin,room,pin,companion=false){
 if(typeof origin!=='string'||!/^https?:\/\/[^\/?#@]+$/.test(origin)||typeof room!=='string'||!room||typeof pin!=='string'||!/^\d{6}$/.test(pin))return '';
 return origin+'/room/'+encodeURIComponent(room)+'#pin='+encodeURIComponent(pin)+(companion?'&view=companion':'');
}

function diagnosticAdvice(cause){
 if(!cause)return 'Sin incidentes recientes prioritarios';
 const actions={
  accept_failed:'Servidor de sala: intentando recuperar el puerto.',
  retry_exhausted:'Servidor de sala: recuperación agotada; reinicia la sala.',
  worker_limit:'Servidor HTTP saturado; espera los reintentos.',
  signaling_limit:'LIVE saturado; espera antes de reconectar.',
  stream_limit:'Demasiadas transferencias multimedia simultáneas.',
  commit_failed:'No se confirmó el cambio; comprueba el almacenamiento.',
  rollback_failed:'No se pudo restaurar el estado; reinicia la sala.'
 };
 if(cause.reason==='operation_failed')return cause.component==='live'?
  'LIVE: operación fallida; se permite recuperación controlada.':'HTTP: operación fallida; comprueba la conexión.';
 return actions[cause.reason]||'Incidente sin diagnóstico concluyente.';
}

function activationPresentation(s){
 if(s.companion||s.ended)return {hidden:true};
 if(s.error){
  if(!['mp4','webm','hls','dash','youtube'].includes(s.format))
   return {hidden:false,disabled:true,state:'error',title:'Este dispositivo no admite el vídeo',hint:'Prueba en la aplicación Android o pide al anfitrión otro formato.',label:'Vídeo no compatible'};
  return {hidden:false,disabled:!s.authorized,state:'error',title:'No se pudo reproducir el vídeo',hint:'Reintenta aquí sin interrumpir la sala. Si persiste, pide ayuda al anfitrión.',label:'↻ Reintentar vídeo'};
 }
 if(!s.ready)return {hidden:false,disabled:true,state:'loading',title:'Preparando vídeo…',hint:'El contenido aparecerá cuando esté listo.',label:'Esperando vídeo…'};
 if(s.blocked)return {hidden:false,disabled:!s.authorized,state:'activate',title:'Toca para ver el vídeo',hint:'Tu navegador necesita permiso para iniciar imagen y sonido.',label:'▶ Activar aquí'};
 if(s.verified)return {hidden:true};
 return {hidden:false,disabled:!s.authorized,state:'activate',title:'Todo listo para ver juntos',hint:'Activa imagen y sonido una vez en cada teléfono.',label:'▶ Empezar a ver'};
}

function seekGestureCurrent(gesture,current){
 return !!gesture&&!!current&&['page','decoder','source','epoch','generation'].every(key=>Object.is(gesture[key],current[key]));
}

function stamp(time){
 if(!Number.isFinite(time))return '--:--';
 const sec=Math.floor(Math.max(0,time));
 const hour=Math.floor(sec/3600),min=Math.floor((sec%3600)/60),seconds=sec%60;
 const clock=String(min).padStart(2,'0')+':'+String(seconds).padStart(2,'0');
 return hour>0?String(hour)+':'+clock:clock;
}

module.exports={guestInvitation,diagnosticAdvice,activationPresentation,seekGestureCurrent,stamp};
