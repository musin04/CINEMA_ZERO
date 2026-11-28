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
   current={type:parts[0],port:Number(parts[1]),protocol:parts[2],mid:null};
   sections.push(current);
  }else if(current&&line.startsWith('a=mid:')){
   const mid=line.slice(6);
   if(current.mid!==null||!mid||mid.length>16||/\s/.test(mid))return null;
   current.mid=mid;
  }
 }
 return sections.length&&sections.length<=33?sections:null;
}
export function validAnswer(sdp,offer){
 if(typeof sdp!=='string'||sdp.length>14000||typeof offer!=='string'||
    /[\u0000-\u0009\u000b\u000c\u000e-\u001f\u007f]/.test(sdp)||/\r(?!\n)/.test(sdp))return false;
 const lines=sdp.split(/\r?\n/);if(lines.at(-1)==='')lines.pop();
 if(lines.length<5||lines[0]!=='v=0'||
    !/^o=\S+ \d+ \d+ IN IP[46] \S+$/.test(lines[1])||
    !/^s=.+$/.test(lines[2])||lines.some(line=>!(/^[a-z]=[^\r\n]*$/.test(line))))return false;
 const firstMedia=lines.findIndex(line=>line.startsWith('m='));
 if(firstMedia<4||!lines.slice(3,firstMedia).some(line=>/^t=\d+ \d+$/.test(line)))return false;
 const sections=mediaSections(lines),offered=mediaSections(offer.split(/\r?\n/));
 if(!sections||!offered||sections.length!==offered.length||!sections.some(s=>s.type==='video'&&s.port>0))return false;
 const mids=new Set();
 for(let i=0;i<sections.length;i++){
  const section=sections[i],original=offered[i];
  if(section.type!==original.type||section.protocol!==original.protocol||
     (original.mid!==null&&section.mid!==original.mid))return false;
  if(section.mid!==null){if(mids.has(section.mid))return false;mids.add(section.mid);}
 }
 return true;
}
export const MAX_HOST_ICE=128;
export function candidateKey(c){return JSON.stringify([c.line,c.mid,c.data]);}
