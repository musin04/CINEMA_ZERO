'use strict';
const fs=require('node:fs'),crypto=require('node:crypto');
function candidateTag(version,sha){
 if(!/^\d+\.\d+\.\d+$/.test(version)||!(/^[a-f0-9]{40}$/.test(sha)))throw Error('Invalid candidate version or SHA');
 return 'v'+version+'-beta.'+sha;
}
function verifyReport(report,manifestRaw,sha){
 if(!/^[a-f0-9]{40}$/.test(sha)||!report||report.schema!==1||report.commit!==sha||report.mode!=='candidate'||report.automated!=='passed'||report.productionCertified!==false)throw Error('Unverified candidate report');
 const digest=crypto.createHash('sha256').update(manifestRaw).digest('hex');
 if(report.contractDigest!==digest)throw Error('Contract manifest digest mismatch');
 const manifest=JSON.parse(manifestRaw);
 const expected=manifest.groups.flatMap(g=>['java','js'].flatMap(kind=>g[kind].map(name=>({group:g.id,kind,name}))));
 const key=x=>JSON.stringify([x.group,x.kind,x.name]);
 if(!Array.isArray(report.passed)||report.passed.length!==expected.length||report.passed.map(key).sort().join('\n')!==expected.map(key).sort().join('\n'))throw Error('Incomplete candidate contract report');
 if(!Array.isArray(report.physicalEvidence)||report.physicalEvidence.length!==manifest.physicalEvidence.length||report.physicalEvidence.some(x=>x.status!=='not_verified')||report.physicalEvidence.map(x=>x.id).sort().join(',')!==manifest.physicalEvidence.slice().sort().join(','))throw Error('Invalid physical evidence claims');
 return true;
}
if(require.main===module){
 const [report,sha,version]=process.argv.slice(2);
 verifyReport(JSON.parse(fs.readFileSync(report,'utf8')),fs.readFileSync('quality/contracts.json','utf8'),sha);
 console.log(candidateTag(version,sha));
}
module.exports={candidateTag,verifyReport};
