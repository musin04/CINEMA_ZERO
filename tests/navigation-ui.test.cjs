'use strict';
const fs=require('node:fs'),assert=require('node:assert/strict');
const read=path=>fs.readFileSync(path,'utf8');
const native=read('app/src/main/java/es/cinemazero/MainActivity.java');
const local=read('app/src/main/assets/watch.html');
const remote=read('remote/watch/index.html');
let count=0;function check(ok,reason){assert(ok,reason);count++;}
for(const name of ['navigationPages','navigationTabs','navigationScroll','showTab(int selected)',
 'navigationPages[i].setVisibility(i==selected?View.VISIBLE:View.GONE)',
 'shell.addView(header,0','shell.addView(bottom','showTab(Math.max',
 'openNavigationMenu','homeStatus.setText']){
 check(native.includes(name),'Android missing persistent navigation: '+name);
}
check(native.includes('setContentView(shell)')&&!native.includes('setContentView(scroll)'),
 'Android still uses the original one-page scrolling root');
check(native.includes('new LinearLayout[4]'),'Android must expose four task-first main destinations');
check(native.includes('String[] tabs={"⌂\\nInicio","▶\\nMi sesión","◎\\nDirecto","☷\\nMás"}'),
 'main navigation must reflect the four user goals');
check(native.includes('sessionSteps=new LinearLayout[stepLabels.length]')&&
 native.includes('String[] stepLabels={"01 · Elegir","02 · Crear","03 · Invitar"}'),
 'session must have an interactive three-stage flow');
check(native.includes('moveControl(invite,control)')&&
 native.includes('showSession(2); // Offer the invitation immediately after starting.'),
 'invitation links and controls must follow successful room creation');
check(native.includes('sourcePickerPanels=new LinearLayout[2]')&&
 native.includes('sourcePickerMode==1?urlInput.getText().toString().trim():""'),
 'local files and online links must be separate explicit choices');
check(native.includes('showSessionStep(currentSessionStep-1)'),
 'Android Back must return through the session steps');
check(native.includes('homePrimaryButton.setText('),
 'home primary action should react to active room state');
check(native.includes('showSourcePicker(0);')&&native.includes('showSourcePicker(1);'),
 'imported files and shared links should activate the matching content picker');
for(const page of ['panel(libraryPage)','panel(roomPage)','panel(livePage)','panel(optionsPage)'])
 check(native.includes(page),'Android feature panel not routed to correct page '+page);
check(native.includes('toolsDrawer.setVisibility(View.GONE)'),'advanced content actions were not collapsed');
check(native.includes('remoteSettings.setVisibility(View.GONE)'),'remote secrets not moved into settings disclosure');
check(native.includes('qrDrawer.setVisibility(View.GONE)')&&native.includes('live.indexOfChild(stop)+1'),'room QR QR should be collapsible and host entrance near start');
check(native.includes('remoteKeyInput.getText().clear()'),'redesign must preserve secret clearing');
check(native.includes('getSharedPreferences("ui",MODE_PRIVATE)'),'Android tab persistence missing');
const required=['czNav','czTabPlayer','czTabLive','czTabParty','czTabInfo',
 'watchShortcuts','openParty','openDirect','socialSection','socialFeed','socialForm',
 'socialText','socialSend','socialModeration','socialToggle','socialClear','socialPulse',
 'reactWatchHeart','reactWatchLaugh','reactWatchClap','reactWatchWow','reactWatchFire',
 'reactPartyHeart','reactPartyLaugh','reactPartyClap','reactPartyWow','reactPartyFire',
 'stage','liveStandby','liveSection','queueSection','roomPeople','statsSection',
 'diagLauncher','diagPanel','infoDetails','accessGate'];
const ids=[...local.matchAll(/\bid="([^"]+)"/g)].map(x=>x[1]);
check(new Set(ids).size===ids.length,'duplicate local room element id');
for(const id of required)check(ids.includes(id),'local room navigation lost '+id);
for(const id of ['play','pause','join','seek','sync','quality','queueHost','queueAdd',
 'participants','toggleGuestControls','liveJoin','liveLeave','liveRotate','liveLandscape'])
 check(ids.includes(id),'redesign deleted original functional control '+id);
check(local.includes("cinemaScreen(stored)"),'selected local room view not restored');
check(local.includes("el('liveStandby').hidden=!!info.active"),'live empty-state not linked to real state');
check(local.includes("body.theater-open .cz-nav{display:none!important}"),
 'mobile menu will overlay immersive player');
check(local.includes('z-index:80')&&local.includes('.access-gate{position:fixed;inset:0;z-index:900'),
 'bottom navigation should not overlay PIN access gate');
for(const id of ['gate','actions','stage','video','advancedMenu','join','activate',
 'fullscreen','landscape','rotate','fit','pip','reconnect','disconnect']){
 check(remote.includes('id="'+id+'"'),'remote web lost control '+id);
}
check(remote.includes('<details class="options-menu"'),'remote options must be collapsible');
check(remote.includes('class="controls primary-controls"'),'remote primary controls not separated');
check(remote.includes('CINEMA ZERO NEXUS · 2.1'),'remote UI version wrong');
check(remote.indexOf('id="gate"')<remote.indexOf('id="stage" hidden')&&
 remote.includes('id="actions"'),
 'remote login must be PIN-first instead of an empty video-first screen');
// Design-system guards: prevent accidentally restoring the old saturated gradients.
check(native.includes('CZ_SURFACE')&&native.includes('CZ_ACCENT')&&
 native.includes('new android.graphics.drawable.RippleDrawable('),
 'native quiet theme or press feedback missing');
check(native.includes('body.addView(overview,0)'),
 'operational status must be prioritized above the decorative hero');
check(native.includes('headline("CINEMA ZERO",17)'),
 'app bar should remain compact on phones');
check(local.includes('NEXUS 2.2')&&local.includes('--void:#0c1117')&&
 local.includes('background:#d8e3eb')&&
 local.includes('body.theater-open .cz-nav{display:none!important}'),
 'room palette or immersive navigation rule missing');
check(remote.includes('--bg:#0c1117')&&remote.includes('--accent:#d8e3eb')&&
 remote.includes('CINEMA ZERO NEXUS · 2.1'),
 'remote theater palette not aligned');
const manifest=read('app/src/main/AndroidManifest.xml');
const theme=read('app/src/main/res/values/styles.xml');
check(manifest.includes('android:theme="@style/CinemaZeroTheme"')&&
 theme.includes('android:windowLightStatusBar">false'),
 'Android system bars / platform theme out of sync');
check(/versionCode\s+23/.test(read('app/build.gradle'))&&
 /versionName '2\.2\.0'/.test(read('app/build.gradle')),
 'social release version must match 2.2.0');
const tv=read('app/src/main/java/es/cinemazero/TvRoomActivity.java');
const media3=read('app/src/main/java/es/cinemazero/NativePlayerActivity.java');
const icon=read('app/src/main/res/drawable/cinema_zero_icon.xml');
const banner=read('app/src/main/res/drawable/cinema_tv_banner.xml');
check(!tv.includes('0xff6662cc')&&!tv.includes('0xff7269C8')&&
 !media3.includes('0xffb1a7ff'),'old saturated TV/Media3 colors remain');
check(icon.includes('#D8E3EB')&&!icon.includes('#8C86FF')&&
 banner.includes('#AABBC8')&&!banner.includes('#7269C8'),
 'launcher icon / TV banner must use the same neutral palette');
check(native.includes('if(getResources().getConfiguration().screenWidthDp<380)'),
 'small Android phones need a compact header fallback');
// Concrete WCAG contrast checks for the visible neutral backgrounds and labels.
const luminance=hex=>{
 const rgb=hex.match(/[0-9a-f]{2}/gi).slice(-3).map(n=>parseInt(n,16)/255);
 const [r,g,b]=rgb.map(c=>c<=.04045?c/12.92:((c+.055)/1.055)**2.4);
 return .2126*r+.7152*g+.0722*b;
};
const contrast=(fg,bg)=>{
 const [high,low]=[luminance(fg),luminance(bg)].sort((a,b)=>b-a);
 return (high+.05)/(low+.05);
};
const nativeColor=token=>{
 const result=native.match(new RegExp('private static final int '+token+'=0xff([0-9a-fA-F]{6})'));
 assert(result,'missing Android design token '+token);
 return result[1];
};
for(const [foreground,background] of [
 ['CZ_TEXT','CZ_BG'],
 ['CZ_TEXT','CZ_SURFACE'],
 ['CZ_MUTED','CZ_SURFACE'],
 ['CZ_MUTED','CZ_RAISED'],
 ['CZ_PRIMARY_INK','CZ_ACCENT']
]){
 check(contrast(nativeColor(foreground),nativeColor(background))>=4.5,
   'insufficient text contrast '+foreground+' against '+background);
}
check(native.includes('b.setMinHeight(dp(52))')&&
 native.includes('nav.setMinHeight(dp(58))')&&
 remote.includes('min-height:47px'),
 'tap targets reduced below comfortable mobile sizes');
check(local.includes("party:['socialSection','queueSection','roomPeople']")&&
 local.includes("if(screen==='queue'||screen==='people')screen='party'"),
 'combined room view must preserve playlists, guests and legacy browser sessions');
check(local.includes("el('openParty').onclick=()=>cinemaScreen('party')")&&
 local.includes("el('openDirect').onclick=()=>cinemaScreen('live')"),
 'film-first shortcuts must actually navigate to the requested screens');
check(local.includes('party:[\'socialSection\',\'queueSection\',\'roomPeople\']'),
 'social activity belongs to the party workspace, never a fifth destination');
check(local.includes("if(socialRevisionSeen>=revision)return")&&
 local.includes('renderSocial(shared);'),
 'social events must update independently of playback revisions');
check(local.includes("body:new URLSearchParams({action:'send',id:presenceId,kind,text})"),
 'social posting must bind to the authenticated presence ID');
check(local.includes('body.textContent=String(item.text')&&
 !local.includes('body.innerHTML=String(item.text'),
 'untrusted chat must render as text, not HTML');
check(native.includes('ownerRoomUrl+"&view=party"')&&
 local.includes("fragments.get('view')"),
 'Android host shortcut must open Sala Viva directly');
check(native.includes('NEXUS 2.2 · STUDIO'),
 'native header must reflect 2.2.0');
console.log('PASS navigation-ui: '+count+' assertions (task-first navigation + Sala Viva integration)');
