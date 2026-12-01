// @room-policy createRoomQueueController (generated; edit web/room/queue-controller.cjs)
const roomQueue=createRoomQueueController({document,el,request:(...args)=>fetch(...args),
 readContext:()=>({roomAuthorized,isHost,lastState,ownerKey,pageEpoch}),apply,show,setTextIfChanged,token,
 confirmFallback:message=>typeof window.confirm==='function'&&window.confirm(message)});
function renderQueue(shared){return roomQueue.renderQueue(shared);}
function queueCommand(action,other={}){return roomQueue.queueCommand(action,other);}
function referenceConfirm(title,message,action){return roomQueue.referenceConfirm(title,message,action);}
roomQueue.bind();

