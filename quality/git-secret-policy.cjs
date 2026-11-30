'use strict';
// Deliberately narrow exceptions for reviewed, immutable historical fixtures.
// No path-wide, rule-wide or current/future commit allowlists.
const fs=require('node:fs');
const rulePattern=/^[a-z0-9_-]{1,80}$/;
const commitPattern=/^[a-f0-9]{40}$/;
const pathPattern=/^[A-Za-z0-9_./-]{1,220}$/;
function valid(x){
 return x&&rulePattern.test(x.rule||'')&&commitPattern.test(x.commit||'')&&pathPattern.test(x.file||'')&&
 !x.file.split('/').some(s=>s==='..'||/[A-Za-z0-9_-]{48,}/.test(s))&&Number.isSafeInteger(x.line)&&x.line>0;
}
const key=x=>JSON.stringify([x.rule,x.commit,x.file,x.line]);
function classify(report,reviewed,exitCode){
 if(!Array.isArray(report)||reviewed?.schema!==1||!Array.isArray(reviewed.reviewed)||
    ![0,17].includes(exitCode)||(exitCode===17)!==(report.length>0))throw Error('Missing or inconsistent scan evidence');
 const allowed=new Set();
 for(const x of reviewed.reviewed){
  if(!valid(x)||typeof x.reason!=='string'||!x.reason.trim()||allowed.has(key(x)))throw Error('Invalid reviewed fixture entry');
  allowed.add(key(x));
 }
 let fixtures=0;const unresolved=[];
 for(const raw of report){
  const x={rule:raw?.RuleID,commit:raw?.Commit,file:raw?.File,line:raw?.StartLine};
  if(valid(x)&&allowed.has(key(x)))fixtures++;
  else unresolved.push(valid(x)?x:{rule:'unknown',commit:'unknown',file:'[location withheld]',line:null});
 }
 return {findings:report.length,reviewedSyntheticFixtures:fixtures,unresolved};
}
if(require.main===module){
 try{
  const result=classify(JSON.parse(fs.readFileSync(process.argv[2],'utf8')),require('./reviewed-git-fixtures.json'),Number(process.argv[3]));
  console.log('Reachable Git history: '+result.findings+' scanner matches; '+result.reviewedSyntheticFixtures+' exact reviewed synthetic fixtures; '+result.unresolved.length+' unreviewed findings.');
  for(const x of result.unresolved)console.log('CREDENTIAL_LOCATION '+JSON.stringify(x));
  if(result.unresolved.length){console.error('Review and rotate any genuine exposed credentials; new beta publication is blocked.');process.exitCode=1;}
 }catch(e){console.error('Credential scan policy failed: '+e.message);process.exitCode=1;}
}
module.exports={classify};
