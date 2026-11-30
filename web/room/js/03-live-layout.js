function liveState(message){el('liveState').textContent=message;}
const liveFrame=el('liveFrame'),liveSection=el('liveSection');
let liveRotation=0;
function updateLiveLayout(){
 const w=Number(liveVideo.videoWidth)||16,h=Number(liveVideo.videoHeight)||9;
 const sideways=liveRotation===90||liveRotation===270;
 liveFrame.classList.toggle('manual-rotate',liveRotation!==0);
 if(liveFrame.style){
  liveFrame.style.aspectRatio=sideways?h+'/'+w:w+'/'+h;
  if(liveFrame.style.setProperty)liveFrame.style.setProperty('--live-aspect',String(sideways?h/w:w/h));
  const bounds=typeof liveFrame.getBoundingClientRect==='function'?
   liveFrame.getBoundingClientRect():{width:0,height:0};
  if(bounds.width>0&&bounds.height>0&&liveFrame.style.setProperty){
   liveFrame.style.setProperty('--rotation',liveRotation+'deg');
   liveFrame.style.setProperty('--rotated-width',(sideways?bounds.height:bounds.width)+'px');
   liveFrame.style.setProperty('--rotated-height',(sideways?bounds.width:bounds.height)+'px');
  }
 }
 el('livePictureInfo').textContent=liveVideo.videoWidth&&liveVideo.videoHeight?
  'Imagen '+w+' × '+h+' · '+((sideways?h<w:w<h)?'Vertical':'Horizontal')+
  (liveRotation?' · Giro local '+liveRotation+'°':''):
  'Esperando fotogramas del directo';
}
function liveClearTheater(){
 el('liveViewOptions').open=false;
 liveSection.classList.remove('live-expanded');
 document.body.classList.remove('live-lockscroll');
}
async function liveEnterFullscreen(){
 liveClearTheater();
 if(document.fullscreenEnabled&&liveSection.requestFullscreen){
  try{await liveSection.requestFullscreen();updateLiveLayout();return}catch(e){}
 }
 if(typeof liveVideo.webkitEnterFullscreen==='function'){
  try{liveVideo.webkitEnterFullscreen();return}catch(e){}
 }
 liveSection.classList.add('live-expanded');
 document.body.classList.add('live-lockscroll');
 updateLiveLayout();
}
async function liveExitFullscreen(){
 if(document.fullscreenElement===liveSection&&document.exitFullscreen)
  try{await document.exitFullscreen()}catch(e){}
 liveClearTheater();updateLiveLayout();
}
el('liveFullscreen').onclick=async()=>{
 if(document.fullscreenElement===liveSection||liveSection.classList.contains('live-expanded'))
  await liveExitFullscreen();
 else await liveEnterFullscreen();
};
el('liveLandscape').onclick=async()=>{
 if(document.fullscreenElement!==liveSection&&!liveSection.classList.contains('live-expanded'))
  await liveEnterFullscreen();
 const orientation=window.screen&&window.screen.orientation;
 if(orientation&&typeof orientation.lock==='function'){
  try{await orientation.lock('landscape');liveState('Vista horizontal activada');return}catch(e){}
 }
 liveState('Bloqueo horizontal no compatible: activa giro automático o usa Girar 90°.');
};
el('liveRotate').onclick=()=>{
 liveRotation=(liveRotation+90)%360;
 el('liveRotate').textContent='↻ Girar '+((liveRotation+90)%360)+'°';
 el('liveRotate').setAttribute('aria-pressed',liveRotation?'true':'false');
 updateLiveLayout();
};
el('liveFit').onclick=()=>{
 const cover=!liveFrame.classList.contains('cover');
 liveFrame.classList.toggle('cover',cover);
 el('liveFit').setAttribute('aria-pressed',cover?'true':'false');
 el('liveFit').textContent=cover?'▣ Ajustar sin recortar':'▣ Rellenar (recorta)';
};
el('livePip').onclick=async()=>{
 try{
  if(document.pictureInPictureElement===liveVideo&&document.exitPictureInPicture)
   await document.exitPictureInPicture();
  else if(document.pictureInPictureEnabled&&liveVideo.requestPictureInPicture&&liveVideo.srcObject)
   await liveVideo.requestPictureInPicture();
  else if(liveVideo.webkitSupportsPresentationMode&&liveVideo.webkitSupportsPresentationMode('picture-in-picture'))
   liveVideo.webkitSetPresentationMode('picture-in-picture');
  else liveState('Ventana flotante no disponible en este navegador');
 }catch(e){liveState('El navegador no ha permitido la ventana flotante');}
};
el('liveRetry').onclick=async()=>{
 liveOptedOut=false;remember('cz_live_optout_'+token,'0');
 liveAutoAttempts=0;liveAutoRetryAt=0;
 liveMissingFrameWarned=false;
 leaveLive();
 await joinLive(false);
};
liveVideo.onresize=updateLiveLayout;
if(window.addEventListener)window.addEventListener('resize',updateLiveLayout);
document.addEventListener('fullscreenchange',()=>{
 if(document.fullscreenElement!==liveSection)liveClearTheater();
 updateLiveLayout();
});
updateLiveLayout();
