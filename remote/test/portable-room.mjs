// The same wire transcript runs against a real Node socket and the Workers runtime.
export const videoOffer=['v=0','o=- 1 1 IN IP4 127.0.0.1','s=-','t=0 0','m=video 9 UDP/TLS/RTP/SAVPF 96','c=IN IP4 0.0.0.0','a=mid:0',
  'a=ice-ufrag:abcd','a=ice-pwd:'+'a'.repeat(22),'a=fingerprint:sha-256 '+Array(32).fill('AA').join(':'),'a=setup:actpass',''].join('\r\n');
export async function portableRoom(call,room){
  const path='/api/rooms/'+room.room, transcript=[];
  async function step(status,route,method,token,body){
    const res=await call(path+route,method,token,body),data=await res.json();
    if(res.status!==status)throw Error(method+' '+route+' expected '+status+' got '+res.status);
    transcript.push(res.status);return data;
  }
  const viewer=await step(200,'/join','POST',null,{pin:room.pin});
  await step(403,'/host/events','GET',viewer.token);
  const chat={text:'Prueba de continuidad',requestId:'message-portable-1'};
  await step(200,'/host/chat','POST',room.ownerToken,chat);
  await step(200,'/host/chat','POST',room.ownerToken,chat);
  await step(409,'/host/chat','POST',room.ownerToken,{...chat,text:'Otro texto'});
  const poll=await step(200,'/guest/poll','GET',viewer.token);
  if(poll.chat.length!==1||poll.chat[0].seq!==1||poll.chat[0].text!==chat.text)throw Error('Chat diverged');
  await step(200,'/guest/usage','POST',viewer.token,{bytes:4096});
  await step(200,'/guest/usage','POST',viewer.token,{bytes:512});
  if((await step(200,'/host/usage','GET',room.ownerToken)).reportedRelayBytes!==4096)throw Error('Accounting diverged');
  return {viewer,transcript};
}
