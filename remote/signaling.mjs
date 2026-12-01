// Structural WebRTC answer validation. The receiving RTCPeerConnection remains
// authoritative for codec compatibility, DTLS and SDP semantic negotiation.
function mediaSections(lines){
 const sections=[];let current=null;
 for(const line of lines){
  if(line.startsWith('m=')){
   const parts=line.slice(2).split(/ +/);
   if(parts.length<4||!/^(audio|video|application)$/.test(parts[0])||
      !/^\d{1,5}$/.test(parts[1])||Number(parts[1])>65535||
      !/^(?:UDP\/TLS\/RTP\/SAVPF|TCP\/TLS\/RTP\/SAVPF|UDP\/DTLS\/SCTP|TCP\/DTLS\/SCTP|DTLS\/SCTP|RTP\/SAVPF)$/.test(parts[2]))return null;
   const formats=parts.slice(3);
   if(parts[0]==='application'?!formats.every(x=>x==='webrtc-datachannel'||/^\d{1,5}$/.test(x)):
       !formats.every(x=>/^\d{1,3}$/.test(x)&&Number(x)<=127))return null;
   current={type:parts[0],port:Number(parts[1]),protocol:parts[2],formats,mid:null,attributes:[]};
   sections.push(current);
  }else if(current&&line.startsWith('a=mid:')){
   const mid=line.slice(6);
   if(current.mid!==null||!mid||mid.length>16||/\s/.test(mid))return null;
   current.mid=mid;
  }else if(current)current.attributes.push(line);
 }
 return sections.length&&sections.length<=33?sections:null;
}
function validTransport(section,session,offer){
 const value=prefix=>{
  const local=section.attributes.filter(line=>line.startsWith(prefix));
  const inherited=session.filter(line=>line.startsWith(prefix));
  const entries=local.length?local:inherited;
  return entries.length===1?entries[0].slice(prefix.length):'';
 };
 const fingerprint=value('a=fingerprint:').split(' ');
 const lengths={'sha-256':32,'sha-384':48,'sha-512':64};
 const bytes=fingerprint[1]?.split(':')||[];
 return /^IN IP[46] \S+$/.test(value('c='))&&
   /^[A-Za-z0-9+/]{4,256}$/.test(value('a=ice-ufrag:'))&&
   /^[A-Za-z0-9+/]{22,256}$/.test(value('a=ice-pwd:'))&&
   (offer?/^(actpass|active|passive)$/:/^(active|passive)$/).test(value('a=setup:'))&&
   fingerprint.length===2&&lengths[fingerprint[0]]===bytes.length&&bytes.every(x=>/^[a-f0-9]{2}$/i.test(x));
}
function parseDescription(sdp,isOffer){
 if(typeof sdp!=='string'||sdp.length>(isOffer?32000:14000)||
    /[\u0000-\u0009\u000b\u000c\u000e-\u001f\u007f]/.test(sdp)||/\r(?!\n)/.test(sdp))return null;
 const lines=sdp.split(/\r?\n/);if(lines.at(-1)==='')lines.pop();
 if(lines.length<5||lines[0]!=='v=0'||
    !/^o=\S+ \d+ \d+ IN IP[46] \S+$/.test(lines[1])||
    !/^s=.+$/.test(lines[2])||lines.some(line=>!(/^[a-z]=[^\r\n]*$/.test(line))))return null;
 const firstMedia=lines.findIndex(line=>line.startsWith('m='));
 if(firstMedia<4||!lines.slice(3,firstMedia).some(line=>/^t=\d+ \d+$/.test(line)))return null;
 const session=lines.slice(3,firstMedia);
 if(lines.filter(line=>line.startsWith('v=')).length!==1||
    lines.filter(line=>line.startsWith('o=')).length!==1||
    lines.filter(line=>line.startsWith('s=')).length!==1)return null;
 const sections=mediaSections(lines);
 if(!sections||!sections.some(s=>s.type==='video'&&s.port>0))return null;
 const mids=new Set();
 for(const section of sections){
  if(section.port>0&&!validTransport(section,session,isOffer))return null;
  if(section.mid===null||mids.has(section.mid))return null;
  mids.add(section.mid);
 }
 return sections;
}
export function validOffer(sdp){return parseDescription(sdp,true)!==null;}
export function validAnswer(sdp,offer){
 const sections=parseDescription(sdp,false),offered=parseDescription(offer,true);
 if(!sections||!offered||sections.length!==offered.length)return false;
 return sections.every((section,i)=>{
  const original=offered[i];
  return section.type===original.type&&section.protocol===original.protocol&&
   section.mid===original.mid&&!(original.port===0&&section.port>0)&&
   section.formats.every(format=>original.formats.includes(format));
 });
}
export function mediaRoutes(sdp){
 return (mediaSections(sdp.split(/\r?\n/))||[]).map(section=>section.port>0?section.mid:null);
}
export function candidateMatches(description,line,mid){
 const route=(Array.isArray(description)?description:mediaRoutes(description))[line];
 return typeof route==='string'&&(!mid||mid===route);
}
export function validCandidate(value){
 return typeof value==='string'&&value.length<=2048&&
  /^candidate:[^\s]+ [1-9][0-9]* (?:UDP|TCP) [0-9]+ [^\s]+ [0-9]{1,5} typ (?:host|srflx|prflx|relay)(?: [^\r\n\u0000]+)?$/i.test(value)&&
  !/[\u0000-\u001f\u007f]/.test(value);
}
export const MAX_HOST_ICE=128;
export function candidateKey(c){return JSON.stringify([c.line,c.mid,c.data]);}

// Only a previously delivered sequence may retire candidates. A missing or old
// acknowledgement leaves entries available for the next authenticated poll.
export function guestIceBatch(peer,ackValues){
  if(ackValues.length){
    const [raw]=ackValues;
    if(ackValues.length!==1||!/^(0|[1-9][0-9]{0,2})$/.test(raw)||Number(raw)>peer.iceDelivered)
      return null;
    const ack=Number(raw);
    if(ack>peer.iceAck){
      peer.iceAck=ack;
      peer.candidates=peer.candidates.filter(c=>c.seq>ack);
    }
  }
  const batch=peer.candidates.slice(0,32);
  if(batch.length)peer.iceDelivered=Math.max(peer.iceDelivered,batch.at(-1).seq);
  return batch;
}
