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
check(native.includes('new LinearLayout[5]'),'Android must present exactly five destinations');
for(const page of ['panel(libraryPage)','panel(roomPage)','panel(livePage)','panel(optionsPage)'])
 check(native.includes(page),'Android feature panel not routed to correct page '+page);
check(native.includes('toolsDrawer.setVisibility(View.GONE)'),'advanced content actions were not collapsed');
check(native.includes('remoteSettings.setVisibility(View.GONE)'),'remote secrets not moved into settings disclosure');
check(native.includes('qrDrawer.setVisibility(View.GONE)')&&native.includes('live.indexOfChild(stop)+1'),'room QR QR should be collapsible and host entrance near start');
check(native.includes('remoteKeyInput.getText().clear()'),'redesign must preserve secret clearing');
check(native.includes('getSharedPreferences("ui",MODE_PRIVATE)'),'Android tab persistence missing');
const required=['czNav','czTabPlayer','czTabLive','czTabQueue','czTabPeople','czTabInfo',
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
check(remote.includes('CINEMA ZERO NEXUS · 2.0'),'remote UI version wrong');
// Design-system guards: prevent accidentally restoring the old saturated gradients.
check(native.includes('CZ_SURFACE')&&native.includes('CZ_ACCENT')&&
 native.includes('new android.graphics.drawable.RippleDrawable('),
 'native quiet theme or press feedback missing');
check(native.includes('body.addView(overview,0)'),
 'operational status must be prioritized above the decorative hero');
check(native.includes('headline("CINEMA ZERO",17)'),
 'app bar should remain compact on phones');
check(local.includes('NEXUS 2.0')&&local.includes('--void:#0c1117')&&
 local.includes('background:#d8e3eb')&&
 local.includes('body.theater-open .cz-nav{display:none!important}'),
 'room palette or immersive navigation rule missing');
check(remote.includes('--bg:#0c1117')&&remote.includes('--accent:#d8e3eb')&&
 remote.includes('CINEMA ZERO NEXUS · 2.0'),
 'remote theater palette not aligned');
const manifest=read('app/src/main/AndroidManifest.xml');
const theme=read('app/src/main/res/values/styles.xml');
check(manifest.includes('android:theme="@style/CinemaZeroTheme"')&&
 theme.includes('android:windowLightStatusBar">false'),
 'Android system bars / platform theme out of sync');
check(/versionCode\s+21/.test(read('app/build.gradle'))&&
 /versionName '2\.0\.0'/.test(read('app/build.gradle')),
 'design release version must match 2.0.0');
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
console.log('PASS navigation-ui: '+count+' assertions (native / LAN / remote preservation + design system)');
