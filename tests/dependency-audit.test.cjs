'use strict';
const assert=require('node:assert/strict');
const {inventory,scan}=require('../quality/dependency-audit.cjs');
(async()=>{
 const rows=inventory([{ecosystem:'Maven',name:'org.example:library',version:'1.0'}],{packages:{'':{},'node_modules/@scope/lib':{version:'2.0'}}});
 assert.equal(rows.length,2);assert.equal(rows[1].name,'@scope/lib');
 const good=await scan(rows,async(url,o)=>{assert.equal(url,'https://api.osv.dev/v1/querybatch');assert.equal(JSON.parse(o.body).queries.length,2);return{ok:true,json:async()=>({results:[{}, {vulns:[{id:'TEST-ADVISORY'}]}]})}});
 assert.equal(good[0].advisory,'TEST-ADVISORY');
 await assert.rejects(()=>scan(rows,async()=>({ok:false,status:503})));
 await assert.rejects(()=>scan(rows,async()=>({ok:true,json:async()=>({results:[{}]})})));
 await assert.rejects(()=>scan(rows,async()=>({ok:true,json:async()=>({results:[{next_page_token:'next'},{}]})})));
 assert.throws(()=>inventory([],{packages:{}}));
 console.log('PASS independent dependency advisory audit: exact inventory, unavailable and incomplete responses fail closed');
})().catch(e=>{console.error(e);process.exitCode=1;});

const gradle=require('node:fs').readFileSync('app/build.gradle','utf8');
assert(gradle.includes("com.google.guava:guava:33.7.2-android")&&gradle.includes('GHSA-xxph-c9ww-hj94'),'Guava minimum patched version constraint missing');
