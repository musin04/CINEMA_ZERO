export function stableUpdateManifest(raw){
 const unavailable={available:false};
 if(typeof raw!=='string'||!raw||raw.length>16384)return unavailable;
 try{
  const m=JSON.parse(raw);
  if(!m||typeof m!=='object'||Array.isArray(m)||typeof m.url!=='string')return unavailable;
  const u=new URL(m.url);
  if(m.packageName!=='es.cinemazero'||!Number.isSafeInteger(m.versionCode)||m.versionCode<1||m.versionCode>2100000000||
     typeof m.versionName!=='string'||!/^\d+\.\d+\.\d+$/.test(m.versionName)||!Number.isSafeInteger(m.size)||m.size<1||m.size>209715200||
     typeof m.sha256!=='string'||!(/^[a-f0-9]{64}$/.test(m.sha256))||u.protocol!=='https:'||u.username||u.password||u.hash||u.port||!u.hostname)return unavailable;
  return {available:true,packageName:m.packageName,versionCode:m.versionCode,versionName:m.versionName,size:m.size,sha256:m.sha256,url:u.href};
 }catch{return unavailable;}
}
