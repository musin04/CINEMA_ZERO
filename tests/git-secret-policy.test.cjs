'use strict';
const assert=require('node:assert/strict');
const {classify}=require('../quality/git-secret-policy.cjs');
const reviewed=require('../quality/reviewed-git-fixtures.json');
const fixture=x=>({RuleID:x.rule,Commit:x.commit,File:x.file,StartLine:x.line,Secret:'DO_NOT_PRINT',Match:'DO_NOT_PRINT'});
const matches=reviewed.reviewed.map(fixture);
assert.equal(matches.length,9);
assert.deepEqual(classify(matches,reviewed,17),{findings:9,reviewedSyntheticFixtures:9,unresolved:[]});
assert.deepEqual(classify([],reviewed,0),{findings:0,reviewedSyntheticFixtures:0,unresolved:[]});
for(const patch of [{Commit:'f'.repeat(40)},{File:'tests/NewTest.java'},{StartLine:999},{RuleID:'github-pat'},{File:'../outside'}]){
 const result=classify([{...matches[0],...patch}],reviewed,17);
 assert.equal(result.reviewedSyntheticFixtures,0);assert.equal(result.unresolved.length,1);
 assert(!JSON.stringify(result).includes('DO_NOT_PRINT'));
}
assert.throws(()=>classify(matches,reviewed,0));
assert.throws(()=>classify([],reviewed,17));
assert.throws(()=>classify(matches,{schema:1,reviewed:[...reviewed.reviewed,reviewed.reviewed[0]]},17));
console.log('PASS exact historical synthetic credential reviews; new location, commit, rule or line remains blocked and raw values withheld');
