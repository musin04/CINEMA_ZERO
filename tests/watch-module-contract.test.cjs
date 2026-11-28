'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const policy={...require('../web/room/policy.cjs'),...require('../web/room/adaptive-policy.cjs'),...require('../web/room/compass-policy.cjs')},{render,assemble,cssOrder,jsOrder}=require('../quality/watch-modules.cjs');
const html=fs.readFileSync('app/src/main/assets/watch.html','utf8');
assert.equal(assemble(),html,'generated delivery must exactly match all editable source fragments');
assert.equal(new Set(cssOrder).size,cssOrder.length);
assert.equal(new Set(jsOrder).size,jsOrder.length);
assert.equal(render(html),html,'checked-in single-response HTML must match its source policies');
const drift=html.replace('return (h?h+', 'return (h?h+/* drift */');
assert.notEqual(drift,html);assert.equal(render(drift),html,'generator restores only the drifted policy');
assert.throws(()=>render(html.replace('// @room-policy imperialPins','// missing imperialPins')));
assert.equal(policy.controlSourceContext({source:{id:5},sourceEpoch:2,stateGeneration:9}).controlEpoch,'2');
assert.equal(policy.controlSourceContext({source:{id:5},sourceEpoch:2}),null);
assert.equal(policy.momentTime(3601),'1:00:01');
assert.equal(policy.chatScrollTarget({nearBottom:false,previousTop:50,height:500,clientHeight:100,anchorBefore:20,anchorAfter:30}),60);
for(const [name,fn] of Object.entries(policy)){
 const start=html.indexOf('function '+name+'('),end=html.indexOf('\n}',start)+2;
 assert.equal(html.slice(start,end),fn.toString());
 new vm.Script(html.slice(start,end));
}
const css=html.slice(html.indexOf('<style>'),html.indexOf('</style>'));
assert((css.match(/!important/g)||[]).length<=1135,'CSS override budget must not increase');
console.log('PASS source-separated room policies, generated single-response HTML and drift detection');
