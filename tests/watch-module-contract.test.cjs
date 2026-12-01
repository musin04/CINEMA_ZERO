'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs'),vm=require('node:vm');
const policy={...require('../web/room/policy.cjs'),...require('../web/room/adaptive-policy.cjs'),...require('../web/room/compass-policy.cjs'),...require('../web/room/presentation-policy.cjs'),...require('../web/room/queue-controller.cjs'),...require('../web/room/diagnostics-controller.cjs'),...require('../web/room/seek-controller.cjs')},{render,assemble,cssOrder,jsOrder,normalizeText}=require('../quality/watch-modules.cjs');
const html=normalizeText(fs.readFileSync('app/src/main/assets/watch.html','utf8'));
const crlf=text=>normalizeText(text).replace(/\n/g,'\r\n');
const readSource=name=>fs.readFileSync(require('node:path').join('web/room',name),'utf8');
assert.equal(assemble(name=>crlf(readSource(name))),html,'CRLF source fragments must produce identical canonical HTML');
assert.equal(render(crlf(html)),html,'CRLF generated markup must preserve every policy');
assert.equal(render(crlf(html).replace('return (h?h+','return (h?h+/* drift */')),html,'CRLF drift must be repaired');
assert.throws(()=>render(crlf(html.replace('// @room-policy imperialPins','// missing imperialPins'))),'missing CRLF marker must fail closed');
const marker='// @room-policy momentTime (generated; edit web/room/policy.cjs)\n';
assert(html.includes(marker));
assert.throws(()=>render(crlf(html.replace(marker,marker+marker))),'duplicate CRLF marker must fail closed');
assert.throws(()=>assemble(name=>name==='watch.template.html'?crlf(readSource(name).replace('__CINEMA_JS_SOURCE__','missing')):crlf(readSource(name))),'missing template placeholder must fail closed');
assert.equal(assemble(),html,'generated delivery must exactly match all editable source fragments');
for(const name of jsOrder){
 assert.doesNotMatch(readSource('js/'+name),/\/\/ @room-policy (\w+) [^\n]+\r?\nfunction \1\(/,'source fragments must use the canonical module body');
}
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
 assert.equal(html.slice(start,end),normalizeText(fn.toString()));
 new vm.Script(html.slice(start,end));
}
assert.equal(policy.guestInvitation('http://192.168.1.1:8765','room','123456',true),'http://192.168.1.1:8765/room/room#pin=123456&view=companion');
assert.equal(policy.guestInvitation('http://a@b','room','123456'),'');
assert.equal(policy.stamp(3601),'1:00:01');
assert.equal(policy.stamp(NaN),'--:--');
assert(policy.activationPresentation({ended:true}).hidden);
assert.equal(policy.activationPresentation({ready:true,authorized:true}).label,'▶ Empezar a ver');
const gesture={page:1,decoder:2,source:3,epoch:4,generation:5};
assert(policy.seekGestureCurrent(gesture,{...gesture}));
for(const key of Object.keys(gesture))assert(!policy.seekGestureCurrent(gesture,{...gesture,[key]:99}));
assert.match(policy.diagnosticAdvice({reason:'retry_exhausted'}),/recuperación agotada/);
const css=html.slice(html.indexOf('<style>'),html.indexOf('</style>'));
assert((css.match(/!important/g)||[]).length<=1078,'CSS override budget must not increase');
console.log('PASS source-separated room policies, generated single-response HTML, LF/CRLF and drift detection');
