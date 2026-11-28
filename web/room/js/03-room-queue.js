// @room-policy createRoomQueueController (generated; edit web/room/queue-controller.cjs)
function createRoomQueueController({document,el,request,readContext,apply,show,setTextIfChanged,token,confirmFallback,now=Date.now,random=Math.random}){
 let lastQueueFingerprint='';
 function referenceConfirm(title,message,action){
  const panel=document.getElementById('referenceConfirm');
  if(!panel||typeof panel.showModal!=='function'||typeof panel.querySelectorAll!=='function'){
   return Promise.resolve(typeof confirmFallback==='function'&&confirmFallback(title+' '+message));
  }
  if(panel.open)return Promise.resolve(false);
  panel.querySelector('#referenceConfirmTitle').textContent=title;
  panel.querySelector('#referenceConfirmMessage').textContent=message;
  panel.querySelector('[data-result="confirm"]').textContent=action;
  const previous=document.activeElement;
  return new Promise(resolve=>{
   const buttons=Array.from(panel.querySelectorAll('[data-result]'));
   const click=event=>panel.close(event.currentTarget.dataset.result);
   const finish=()=>{
    buttons.forEach(b=>b.removeEventListener('click',click));
    if(previous&&typeof previous.focus==='function'&&previous.isConnected)previous.focus();
    resolve(panel.returnValue==='confirm');
   };
   panel.returnValue='cancel';
   buttons.forEach(b=>b.addEventListener('click',click));
   panel.addEventListener('close',finish,{once:true});
   panel.showModal();
   panel.querySelector('.confirm-actions [data-result="cancel"]').focus();
  });
 }
 
 /** Only the owner can change the room's ordered playlist. */
 function renderQueue(shared){
  const isHost=readContext().isHost;
  if(!Array.isArray(shared.queue))return; // 1.0 mock/backwards compatibility
  const fingerprint=String(shared.queueRevision)+'/'+String(shared.sourceEpoch)+'/'+isHost;
  setTextIfChanged(el('queueMeta'),shared.queue.length+' vídeos · '+
   'Ahora '+(Number(shared.queueIndex)+1)+'/'+shared.queue.length+
   ' · Siguiente '+(shared.autoNext?'automático':'manual'));
  el('queueHost').hidden=!isHost;
  setTextIfChanged(el('queueAuto'),shared.autoNext?'Autoavance: sí':'Autoavance: no');
  if(fingerprint===lastQueueFingerprint)return;
  lastQueueFingerprint=fingerprint;
  const container=el('queueItems');
  const rows=[];
  shared.queue.forEach((track,index)=>{
   const line=document.createElement('div');
   line.className='queue-item'+(track.current?' current':'');
   const thumbnail=document.createElement('span');thumbnail.className='cinema-queue-thumb';thumbnail.setAttribute('aria-hidden','true');thumbnail.textContent=track.current?'▶':String(index+1).padStart(2,'0');
   const name=document.createElement('span');
   name.className='queue-item-title';
   name.textContent=(track.current?'▶ ':'')+(index+1)+'. '+String(track.title||'Vídeo');
   const kind=document.createElement('span');kind.className='queue-item-format';
   kind.textContent=String(track.format||'');
   line.append(thumbnail,name,kind);
   if(isHost){
    for(const [title,action,disabled] of [
     ['↑','up',index===0],['↓','down',index===shared.queue.length-1],
     ['✕','remove',shared.queue.length===1]]){
     const button=document.createElement('button');button.type='button';
     button.textContent=title;button.disabled=disabled;
     button.setAttribute('aria-label',action+' '+String(track.title||'Vídeo'));
     button.onclick=async()=>{
      if(action==='remove'&&!await referenceConfirm('¿Eliminar de la cola?','Este vídeo se eliminará solo de la cola de esta sala.','Eliminar'))return;
      return queueCommand(action,{id:track.id});
     };
     line.append(button);
    }
   }
   rows.push(line);
  });
  container.replaceChildren(...rows);
 }
 async function queueCommand(action,other={}){
  const {roomAuthorized,isHost,lastState,ownerKey,pageEpoch}=readContext();
  const isCurrent=()=>{const current=readContext();return current.roomAuthorized&&current.isHost&&current.ownerKey===ownerKey&&current.pageEpoch===pageEpoch;};
  if(!roomAuthorized||!isHost){show('Solo el anfitrión gestiona la lista.',true);return}
  const commandId='queue'+now().toString(36)+random().toString(36).slice(2).padEnd(16,'0');
  const body=new URLSearchParams({action,commandId});
  if(lastState&&Number.isSafeInteger(lastState.queueRevision))body.set('queueRevision',String(lastState.queueRevision));
  if(Number.isSafeInteger(other.id))body.set('id',String(other.id));
  if(typeof other.title==='string')body.set('title',other.title);
  if(typeof other.url==='string')body.set('url',other.url);
  try{
   const options={method:'POST',headers:{'Content-Type':'application/x-www-form-urlencoded',
     'X-Cinema-Control':'1','X-Cinema-Owner':ownerKey},
    body,credentials:'same-origin',cache:'no-store'};
   let response;
   try{response=await request('/api/queue/'+token,options)}
   catch(networkError){
    // One transport-only retry, with exactly the same receipt and payload.
    if(!isCurrent())return;
    response=await request('/api/queue/'+token,options);
   }
   if(!response.ok){
    const message=typeof response.text==='function'?await response.text():'';
    throw Error(message||'Servidor rechazó la operación ('+response.status+')');
   }
   const state=await response.json();
   if(isCurrent())await apply(state,true);
  }catch(e){if(isCurrent())show('No se pudo modificar la cola: '+e.message,true)}
 }
 function bind(){
  el('queueAdd').onclick=()=>{
   const url=String(el('queueUrl').value||'').trim();
   const title=String(el('queueTitle').value||'').trim();
   if(!url){show('Pega una URL HTTPS de vídeo para añadirla.',true);return}
   queueCommand('add',{url,title});
   el('queueUrl').value='';el('queueTitle').value='';
  };
  el('queueNext').onclick=()=>queueCommand('next');
  el('queuePrevious').onclick=()=>queueCommand('previous');
  el('queueAuto').onclick=()=>{const {lastState}=readContext();return queueCommand(lastState&&lastState.autoNext?'auto-off':'auto-on');};
 }
 return {renderQueue,queueCommand,referenceConfirm,bind,reset:()=>{lastQueueFingerprint='';}};
}
const roomQueue=createRoomQueueController({document,el,request:(...args)=>fetch(...args),
 readContext:()=>({roomAuthorized,isHost,lastState,ownerKey,pageEpoch}),apply,show,setTextIfChanged,token,
 confirmFallback:message=>typeof window.confirm==='function'&&window.confirm(message)});
function renderQueue(shared){return roomQueue.renderQueue(shared);}
function queueCommand(action,other={}){return roomQueue.queueCommand(action,other);}
function referenceConfirm(title,message,action){return roomQueue.referenceConfirm(title,message,action);}
roomQueue.bind();

let lastDiagnosticsPaint=0,serverDiagAt=0,serverDiagBusy=false,serverDiagnosis=null;
