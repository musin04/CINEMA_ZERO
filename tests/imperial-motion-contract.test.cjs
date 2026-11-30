'use strict';
const assert=require('node:assert/strict'),fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8').replace(/\r\n/g,'\n');
const css=read('web/room/css/05-chat-layout.css'),html=read('app/src/main/assets/watch.html'),remote=read('remote/watch/index.html');
const native=read('app/src/main/java/es/cinemazero/CinemaMotion.java');
const lanMotion=css.slice(css.indexOf('/* Imperial Motion:'));
const remoteMotion=remote.slice(remote.indexOf('/* Remote receiver: same motion tokens;'),remote.indexOf('</style>'));
function verifyMotion(source){
 assert.match(source,/@media \(prefers-reduced-motion: no-preference\)/);
 for(const token of ['--imperial-motion-press:85ms','--imperial-motion-release:145ms','--imperial-motion-enter:190ms','scale:.985','imperial-motion-enter','imperial-motion-signal 540ms ease-in-out 2'])assert(source.includes(token),'Missing motion token '+token);
 assert.doesNotMatch(source,/\binfinite\b|\bwill-change\s*:|transition\s*:\s*all|filter\s*:|animation[^;{}]*\blinear\s+infinite/);
 // Permit composited scale/opacity and a small border-color state change only.
 for(const declaration of source.matchAll(/transition\s*:\s*([^;}]+)/g)){
  const props=declaration[1].split(/,(?![^()]*\))/).map(x=>x.trim().split(/\s+/)[0]);
  assert(props.every(x=>['scale','opacity','border-color'].includes(x)),'Unexpected transitioned property '+props);
 }
 assert.doesNotMatch(source,/\b(?:height|width|margin|padding|top|left|bottom|right|grid-template-areas)\s*:/);
}
verifyMotion(lanMotion);verifyMotion(remoteMotion);
assert(html.includes(lanMotion),'Shipped HTML must include the same motion rules');
assert(lanMotion.includes('body:not(.tv-mode)'));
assert(html.includes('scroll-behavior:auto!important;animation:none!important;transition:none!important'),'reduced-motion CSS must disable transition and animation rather than shorten duration');
for(const [needle,replacement] of [
 ['prefers-reduced-motion: no-preference','prefers-reduced-motion: reduce'],
 ['540ms ease-in-out 2','540ms ease-in-out infinite'],
 ['transition:scale','transition:all']
]){
 const mutated=lanMotion.replace(needle,replacement);
 assert.notEqual(mutated,lanMotion);assert.throws(()=>verifyMotion(mutated));
}
assert.match(native,/ValueAnimator\.areAnimatorsEnabled\(\)/);
assert.match(native,/view\.animate\(\)\.cancel\(\)/);
assert.match(native,/view\.setVisibility\(target\)/);
assert.match(native,/!view\.isAttachedToWindow\(\)\|\|!view\.isShown\(\)/);
assert.match(native,/view\.getStateListAnimator\(\)!=null/);
assert.doesNotMatch(native,/postDelayed|setRepeatCount|withEndAction|setLayerType|\.setOnTouchListener/);
for(const [file,token] of [
 ['MainActivity.java','CinemaMotion.visible(navigationPages[i],i==selected)'],
 ['MainActivity.java','CinemaMotion.visible(sessionSteps[i],active)'],
 ['CinemaSettingsView.java','CinemaMotion.visible(optionsPanels[i],i==category)'],
 ['NativePlayerActivity.java','CinemaMotion.visible(controls,visible)'],
 ['CinemaNavigationMenu.java','CinemaMotion.enabled()?R.style.CinemaObsidianDialogAnimation:0'],
 ['CinemaDialog.java','CinemaMotion.enabled()?'],
 ['CinemaUiFactory.java','CinemaMotion.pressFeedback(tile)'],
 ['TvRoomActivity.java','CinemaMotion.tvFocus(view,focused)']
])assert(read('app/src/main/java/es/cinemazero/'+file).includes(token),file+' does not use shared motion');
for(const name of ['obsidian_dialog_in','obsidian_dialog_out','obsidian_sheet_in','obsidian_sheet_out']){
 const xml=read('app/src/main/res/anim/'+name+'.xml');
 for(const match of xml.matchAll(/android:duration="(\d+)"/g))assert(Number(match[1])<=220);
 assert.doesNotMatch(xml,/repeatCount|repeatMode/);
}
assert(fs.existsSync('app/src/androidTest/java/es/cinemazero/CinemaMotionInstrumentedTest.java'));
console.log('PASS Imperial motion tokens, reduced motion, bounded animations, source delivery and native integrations');
