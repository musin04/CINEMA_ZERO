'use strict';
// A separate public advisory source, with explicit failure on unavailable evidence.
const fs=require('node:fs');
function inventory(maven,lock){
 if(!Array.isArray(maven)||!maven.length||!lock?.packages)throw Error('Missing resolved dependency inventory');
 const rows=[...maven];
 for(const [key,p] of Object.entries(lock.packages)){
  if(!key)continue;
  const name=key.split('node_modules/').at(-1);
  if(!name||!p.version)throw Error('Unresolved npm package '+name);
  rows.push({ecosystem:'npm',name,version:p.version});
 }
 if(!rows.some(r=>r.ecosystem==='npm'))throw Error('No bundled JS dependencies resolved');
 for(const r of rows)if(!['Maven','npm'].includes(r.ecosystem)||typeof r.name!=='string'||!r.name||typeof r.version!=='string'||!r.version)throw Error('Invalid resolved dependency');
 return [...new Map(rows.map(r=>[r.ecosystem+'|'+r.name+'|'+r.version,r])).values()];
}
async function scan(rows,query=fetch){
 const findings=[];
 for(let i=0;i<rows.length;i+=100){
  const batch=rows.slice(i,i+100);
  const response=await query('https://api.osv.dev/v1/querybatch',{method:'POST',headers:{'Content-Type':'application/json'},
   body:JSON.stringify({queries:batch.map(r=>({package:{ecosystem:r.ecosystem,name:r.name},version:r.version}))}),signal:AbortSignal.timeout(30000)});
  if(!response.ok)throw Error('OSV unavailable: '+response.status);
  const body=await response.json();
  if(!Array.isArray(body.results)||body.results.length!==batch.length)throw Error('Incomplete OSV response');
  body.results.forEach((r,j)=>{
   if(!r||typeof r!=='object'||Array.isArray(r)||r.next_page_token||r.vulns!==undefined&&!Array.isArray(r.vulns))throw Error('Incomplete or invalid vulnerability result');
   for(const v of r.vulns||[]){if(typeof v.id!=='string'||!v.id)throw Error('Invalid advisory ID');findings.push({...batch[j],advisory:v.id});}
  });
 }
 return findings;
}
if(require.main===module)(async()=>{
 try{
  const [m,l,out]=process.argv.slice(2);
  if(!m||!l||!out)throw Error('Usage: dependency-audit.cjs MAVEN.json PACKAGE-LOCK.json REPORT.json');
  const rows=inventory(JSON.parse(fs.readFileSync(m)),JSON.parse(fs.readFileSync(l)));
  const findings=await scan(rows);
  fs.writeFileSync(out,JSON.stringify({source:'OSV',checkedAt:new Date().toISOString(),count:rows.length,findings,scope:'resolved release Maven and bundled JS; does not certify native binary internals, licenses or application code'},null,2));
  console.log('OSV dependency scan: '+rows.length+' resolved packages; '+findings.length+' findings');
  for(const finding of findings)console.log(finding.ecosystem+' '+finding.name+' '+finding.version+' '+finding.advisory);
  if(findings.length)process.exitCode=1;
 }catch(e){console.error(e.message);process.exitCode=1;}
})();
module.exports={inventory,scan};
