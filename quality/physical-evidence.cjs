'use strict';
// Evidence integrity and completeness, never an assertion of physical truth.
const fs=require('node:fs'),path=require('node:path'),crypto=require('node:crypto');
const sha256=file=>crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
const hex=(v,n)=>typeof v==='string'&&v.length===n&&/^[a-f0-9]+$/.test(v);
const required=require('./contracts.json').physicalEvidence;
function validate(report,{commit,apkSha256,root}){
 const errors=[],fail=x=>errors.push(x);
 if(!hex(commit,40)||!hex(apkSha256,64))throw Error('Expected full commit and APK SHA-256');
 if(!report||report.schema!==1||report.commit!==commit||report.apkSha256!==apkSha256)fail('Candidate identity mismatch');
 if(report?.environment!=='physical'||report?.synthetic!==false)fail('Physical, non-synthetic observations required');
 if(typeof report?.reviewer!=='string'||!report.reviewer.trim())fail('Reviewer missing');
 const rows=Array.isArray(report?.checks)?report.checks:[];
 if(rows.length!==required.length||new Set(rows.map(r=>r?.id)).size!==rows.length)fail('Incomplete or duplicate evidence inventory');
 const seen=new Set(),positive=n=>Number.isFinite(n)&&n>0,nonnegative=n=>Number.isFinite(n)&&n>=0;
 for(const row of rows){
  if(!row||!required.includes(row.id)){fail('Unknown check');continue;}
  seen.add(row.id);
  if(row.status!=='passed')fail(row.id+': not passed');
  if(['device','os','scenario'].some(k=>typeof row[k]!=='string'||!row[k].trim()))fail(row.id+': missing device/OS/scenario');
  const start=Date.parse(row.startedAt),end=Date.parse(row.finishedAt);
  if(!Number.isFinite(start)||!Number.isFinite(end)||end<=start||end>Date.now()+60000)fail(row.id+': invalid time range');
  const m=row.measurements||{};
  const hours={'two-hour-playback':2,'eight-hour-playback':8,'twenty-four-hour-playback':24}[row.id];
  if(hours&&!(end-start>=hours*3600000&&m.crashes===0&&m.unexpectedDisconnects===0&&m.unexpectedRestarts===0&&Array.isArray(m.viewerCounts)&&[1,2,4].every(n=>m.viewerCounts.includes(n))))fail(row.id+': stability/viewer matrix criteria unmet');
  if(row.id==='network-reconnection'&&!(nonnegative(m.recoverySeconds)&&m.recoverySeconds<=5&&m.sessionRetained===true))fail(row.id+': recovery criteria unmet');
  if(row.id==='energy-cpu-memory-baseline'&&!(nonnegative(m.cpuPercent)&&positive(m.peakPssMiB)&&nonnegative(m.batteryDrainPercentPerHour)&&nonnegative(m.droppedFramesPercent)&&m.droppedFramesPercent<=1&&nonnegative(m.thermalStatus)&&positive(m.fps)&&positive(m.lanLatencyMs)&&m.lanLatencyMs<300&&nonnegative(m.syncP95Ms)&&m.syncP95Ms<250))fail(row.id+': incomplete or failing measured baseline');
  if(row.id==='signed-upgrade'&&!(m.sameSigner===true&&m.dataRetained===true&&m.versionAdvanced===true))fail(row.id+': upgrade criteria unmet');
  if(row.id==='usability'){
   const tasks=['create-room','invite','join','play','chat','exit'];
   const people=Array.isArray(m.observations)?m.observations:[];
   if(!(Number.isInteger(m.participants)&&m.participants>=5&&m.criticalFailures===0&&people.length===m.participants&&new Set(people.map(x=>x?.participant)).size===people.length&&people.every(x=>typeof x?.participant==='string'&&x.participant.trim()&&x.firstTime===true&&x.assisted===false&&Array.isArray(x.completed)&&tasks.every(t=>x.completed.includes(t)))))fail(row.id+': usability observations incomplete');
  }
  if(row.id==='chromecast-real'&&!(m.physicalReceiver===true&&m.playback===true&&m.controls===true))fail(row.id+': physical Cast criteria unmet');
  if(row.id==='android-device-matrix'&&!(Array.isArray(m.formFactors)&&['phone','tablet','tv'].every(f=>m.formFactors.includes(f))&&m.criticalFailures===0))fail(row.id+': device matrix incomplete');
  if(row.id==='remote-turn-real'&&!(m.independentNetworks===true&&m.forcedRelay===true&&m.selectedRoute==='relay'&&m.videoReceived===true&&m.audioReceived===true))fail(row.id+': real TURN not demonstrated');
  if(row.id==='browser-physical'&&!(Array.isArray(m.browsers)&&['Safari','Firefox'].every(b=>m.browsers.includes(b))&&m.actualDevices===true&&m.criticalFailures===0))fail(row.id+': actual browser/device matrix incomplete');
  if(row.id==='accessibility-physical'&&!(m.talkBack===true&&m.tvDpad===true&&Number.isFinite(m.fontScalePercent)&&m.fontScalePercent>=200&&m.criticalFailures===0))fail(row.id+': accessibility evidence incomplete');
  if(row.id==='imperial-visual-review'&&!(hex(m.approvedReferenceSha256,64)&&m.humanReviewed===true&&m.criticalDifferences===0))fail(row.id+': approved visual reference not reviewed');
  if(!Array.isArray(row.artifacts)||!row.artifacts.length){fail(row.id+': evidence file missing');continue;}
  for(const a of row.artifacts){
   try{
    if(!a||typeof a.file!=='string'||path.isAbsolute(a.file)||!hex(a.sha256,64))throw Error('invalid reference');
    const base=fs.realpathSync(root),file=fs.realpathSync(path.resolve(base,a.file));
    const rel=path.relative(base,file);
    if(!rel||rel==='..'||rel.startsWith('..'+path.sep)||path.isAbsolute(rel)||!fs.statSync(file).isFile())throw Error('outside evidence directory');
    if(sha256(file)!==a.sha256)throw Error('checksum mismatch');
   }catch(e){fail(row.id+': '+e.message);}
  }
 }
 for(const id of required)if(!seen.has(id))fail('Missing check '+id);
 return {valid:errors.length===0,errors,productionCertified:false,requiresHumanReview:true};
}
if(require.main===module){
 try{
  const [file,commit,apk]=process.argv.slice(2);
  if(!file||!commit||!apk)throw Error('Usage: node quality/physical-evidence.cjs REPORT.json COMMIT APK');
  const result=validate(JSON.parse(fs.readFileSync(file,'utf8')),{commit,apkSha256:sha256(apk),root:path.dirname(path.resolve(file))});
  console.log(JSON.stringify(result,null,2));if(!result.valid)process.exitCode=1;
 }catch(e){console.error(e.message);process.exitCode=1;}
}
module.exports={validate,sha256};
