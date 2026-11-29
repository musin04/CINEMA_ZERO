'use strict';
const fs=require('node:fs'),assert=require('node:assert/strict');
const read=path=>fs.readFileSync(path,'utf8');
const native=read('app/src/main/java/es/cinemazero/MainActivity.java');
const design=read('app/src/main/java/es/cinemazero/CinemaUiFactory.java');
const home=read('app/src/main/java/es/cinemazero/CinemaHomeView.java');
const settings=read('app/src/main/java/es/cinemazero/CinemaSettingsView.java');
const source=read('app/src/main/java/es/cinemazero/CinemaSourceView.java');
const invitation=read('app/src/main/java/es/cinemazero/CinemaInvitationView.java');
const roomCreation=read('app/src/main/java/es/cinemazero/CinemaRoomCreationView.java');
const ecosystem=read('app/src/main/java/es/cinemazero/CinemaEcosystemNavigation.java');
const remoteLive=read('app/src/main/java/es/cinemazero/CinemaRemoteLiveView.java');
const popup=read('app/src/main/java/es/cinemazero/CinemaNavigationMenu.java');
const local=read('app/src/main/assets/watch.html');
const remote=read('remote/watch/index.html');
let count=0;function check(ok,reason){assert(ok,reason);count++;}
check(native.includes('navigationMenuController.openNavigationMenu(anchor)')&&native.includes('navigationMenuController.close()'),'popup lifecycle must be delegated');
check(popup.includes('popup.showAsDropDown(anchor,dp(-5),dp(3),Gravity.END)')&&popup.includes('anchor.setSelected(false);anchor.setBackground(null)'),'popup appearance and dismissal must remain intact');
for(const name of ['navigationPages','navigationTabs','navigationScroll','showTab(int selected)',
 'navigationPages[i].setVisibility(i==selected?View.VISIBLE:View.GONE)',
 'shell.addView(header,0','shell.addView(bottom','showTab(Math.max',
 'openNavigationMenu','setTextIfChanged(homeStatus,']){
 check(native.includes(name),'Android missing persistent navigation: '+name);
}
check(native.includes('setContentView(shell)')&&!native.includes('setContentView(scroll)'),
 'Android still uses the original one-page scrolling root');
check(native.includes('new LinearLayout[4]'),'Android must expose four task-first main destinations');
check(native.includes('String[] tabs={"Inicio","Salas","Actividad","Perfil"}')&&
 native.includes('nav.setCompoundDrawables(null,tabIcon,null,null)'),
 'main navigation must reflect the four user goals');
check(native.includes('sessionSteps=new LinearLayout[stepLabels.length]')&&
 native.includes('String[] stepLabels={"01 · Elegir","02 · Crear","03 · Invitar"}'),
 'session must have an interactive three-stage flow');
check(invitation.includes('moveControl(invite,control)')&&
 native.includes('showSession(2); // The code/QR become available as soon as the server is ready.'),
 'invitation links and controls must follow successful room creation');
check(source.includes('sourcePickerPanels=new LinearLayout[2]')&&
 native.includes('sourcePickerMode==1?urlInput.getText().toString().trim():""'),
 'local files and online links must be separate explicit choices');
check(native.includes('showSessionStep(currentSessionStep-1)'),
 'Android Back must return through the session steps');
check(native.includes('setTextIfChanged(homePrimaryButton,'),
 'home primary action should react to active room state');
check(native.includes('showSourcePicker(0);')&&native.includes('showSourcePicker(1);'),
 'imported files and shared links should activate the matching content picker');
for(const [page,implementation,wiring] of [
 ['panel(libraryPage)',source,'sourceView.build(libraryPage)'],
 ['panel(roomPage)',roomCreation,'roomCreation.build(roomPage)'],
 ['panel(livePage)',remoteLive,'remoteLiveView.build(livePage)'],
 ['panel(optionsPage)',settings,'settingsView.build(optionsPage)']
])check(implementation.includes(page)&&native.includes(wiring),'Android feature panel not routed to correct page '+page);
check(native.includes('remoteLiveView.attachTeaser(livePage)')&&native.includes('remoteLiveView.render()'),'remote panel must remain reachable and receive state');
check(native.includes('invitationView.render(status,roomActive,preparing,live,pin,currentRoomUrl,ownerRoomUrl)'),'invitation must receive authoritative credentials and state');
check(source.includes('toolsDrawer.setVisibility(View.GONE)'),'advanced content actions were not collapsed');
check(remoteLive.includes('remoteSettings.setVisibility(View.GONE)'),'remote secrets not moved into settings disclosure');
check(roomCreation.includes('qrDrawer.setVisibility(View.GONE)')&&roomCreation.includes('live.indexOfChild(stop)+1'),'room QR QR should be collapsible and host entrance near start');
check(remoteLive.includes('remoteKeyInput.getText().clear()'),'redesign must preserve secret clearing');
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
check(remote.includes('CINEMA PRO'),'remote UI version wrong');
check(remote.indexOf('id="gate"')<remote.indexOf('id="stage" hidden')&&
 remote.includes('id="actions"'),
 'remote login must be PIN-first instead of an empty video-first screen');
// Design-system guards: prevent accidentally restoring the old saturated gradients.
check(native.includes('CZ_SURFACE')&&native.includes('CZ_ACCENT')&&
 design.includes('new android.graphics.drawable.RippleDrawable('),
 'native quiet theme or press feedback missing');
check(native.includes('homePrimaryButton=homeFeature.primary')&&home.includes('homePrimaryButton=watchTogether')&&
 home.includes('body.addView(overview,body.indexOfChild(feature)+1)')&&
 home.includes('headline("Bienvenido a\\nCinema Pro",30)')&&
 native.includes('headerStatus=text('),
 'premium ONE TAP hero must precede concise live-room status');
check(native.includes('brand=headline("CINEMA PRO",18)')&&
 native.includes('wordmark.setSpan('),
 'premium wordmark must retain readable typography and violet accent');
check(local.includes('--void:#0c0718')&&
 local.includes('.btn-primary{background:linear-gradient(120deg,#ce7fff,#952de9,#7422bf)')&&
 local.includes('body.theater-open .cz-nav{display:none!important}'),
 'premium violet room palette or immersive navigation rule missing');
check(remote.includes('--bg:#0c0718')&&remote.includes('--accent:#b95bfa')&&
 remote.includes('CINEMA PRO'),
 'remote theater palette not aligned with violet theme');
const manifest=read('app/src/main/AndroidManifest.xml');
const theme=read('app/src/main/res/values/styles.xml');
check(manifest.includes('android:theme="@style/CinemaZeroTheme"')&&
 theme.includes('android:windowLightStatusBar">false'),
 'Android system bars / platform theme out of sync');
check(require('../quality/version.cjs').readVersion(read('app/build.gradle')).code>0,
 'AURA release version must match 3.1.0');
const tv=read('app/src/main/java/es/cinemazero/TvRoomActivity.java');
const media3=read('app/src/main/java/es/cinemazero/NativePlayerActivity.java');
const icon=read('app/src/main/res/drawable/cinema_zero_icon.xml');
const banner=read('app/src/main/res/drawable/cinema_tv_banner.xml');
check(!tv.includes('0xff6662cc')&&!tv.includes('0xff7269C8')&&
 !media3.includes('0xffb1a7ff'),'old saturated TV/Media3 colors remain');
check(icon.includes('#B95BFA')&&!icon.includes('#83CAFF')&&
 banner.includes('#B95BFA')&&!banner.includes('#83CAFF'),
 'launcher icon / TV banner must use violet accent');
check(native.includes('brand.setEllipsize(android.text.TextUtils.TruncateAt.END)')&&
 home.includes('row.setMinimumHeight(dp(84))')&&
 native.includes('new LinearLayout.LayoutParams(0,-2,1)'),
 'small Android phones need a responsive wordmark and accessible source rows');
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
 const result=design.match(new RegExp('static final int '+token+'=0xff([0-9a-fA-F]{6})'));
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
check(design.includes('b.setMinHeight(dp(accent?56:52))')&&
 native.includes('nav.setMinHeight(dp(56))')&&
 remote.includes('min-height:47px'),
 'tap targets reduced below comfortable mobile sizes');
check(local.includes("party:['socialSection','queueSection','roomPeople']")&&
 local.includes("if(screen==='queue'||screen==='people')screen='party'"),
 'combined room view must preserve playlists, guests and legacy browser sessions');
check(local.includes("el('openParty').onclick=()=>cinemaOpenSocial('chat')")&&
 local.includes("el(czTabButtons[name]).onclick=()=>cinemaScreen(name)")&&
 local.includes("el('openDirect').onclick=()=>cinemaScreen('live')"),
 'film-first shortcuts must actually navigate to the requested screens');
check(local.includes('party:[\'socialSection\',\'queueSection\',\'roomPeople\']'),
 'social activity belongs to the party workspace, never a fifth destination');
check(local.includes("if(!Number.isSafeInteger(revision)||socialRevisionSeen>=revision)return")&&
 local.includes('renderSocial(shared);'),
 'social events must update independently of playback revisions');
check(local.includes("body:new URLSearchParams({action:'send',id:presenceId,kind,text})"),
 'social posting must bind to the authenticated presence ID');
check(local.includes('body.textContent=String(item.text')&&
 !local.includes('body.innerHTML=String(item.text'),
 'untrusted chat must render as text, not HTML');
check(ecosystem.includes('actions.ownerRoomUrl()+"&view=party"')&&native.includes('ecosystemNavigation.openSalaViva()')&&
 local.includes("fragments.get('view')"),
 'Android host shortcut must open Sala Viva directly');
check(native.includes('wordmark.setSpan(')&&
 home.includes('addQuickSource(sources,R.drawable.cz_art_folder,"Vídeo local",0)')&&
 home.includes('homePrimaryButton=watchTogether'),
 'AURA native header, cinematic hero and functional ONE TAP action must stay linked');
// LUMEN: all visual thumbnails are actual offline vectors and every card navigates.
const artNames=['movie','room','live','chat','wifi','tv','diagnostics','privacy','queue','invite'];
for(const name of artNames){
 const art=read('app/src/main/res/drawable/cz_art_'+name+'.xml');
 check(art.includes('<vector')&&art.includes('android:pathData=')&&
  art.includes('android:strokeColor='),
  'illustrated function tile has no genuine vector art: '+name);
}
check(native.includes('private LinearLayout actionTile(')&&
 native.includes('private FrameLayout iconArt(')&&
 native.includes('private void tilePair('),
 'native feature cards need real vector illustrations and responsive layout');
for(const title of ['Ver juntos','Sala Viva','LIVE Share','Ecosistema','Wi-Fi y red','Android TV','Diagnóstico','Privacidad']){
 check(native.includes('"'+title+'"')||home.includes('"'+title+'"')||settings.includes('"'+title+'"')||roomCreation.includes('"'+title+'"'),'missing illustrated native destination '+title);
}
check(native.includes('showOptionsCategory(int category)')&&
 settings.includes('optionsHub.setVisibility(category<0?View.VISIBLE:View.GONE)')&&
 settings.includes('optionsPanels[i].setVisibility(i==category?View.VISIBLE:View.GONE)'),
 'options must open a single functional category instead of stacking settings');
check(native.includes('showOptionsCategory(-1);return;'),
 'Android Back must return from an options detail to the illustrated gallery');
check(remoteLive.includes('remote.setVisibility(View.GONE)')&&
 remoteLive.includes('remoteTeaser=actionTile('),
 'advanced remote LIVE setup must be initially collapsed but accessible');
check(local.includes('id="infoDashboard"')&&
 local.includes('id="infoQuality"')&&local.includes('id="infoDiagnostics"')&&
 local.includes('id="infoHelp"')&&local.includes('id="infoTV"')&&
 local.includes('id="infoBackButton"'),
 'web control gallery must expose illustrated, actionable destinations');
check(local.includes("el('infoQuality').onclick=()=>showInfoCategory('quality')")&&
 local.includes("el('infoDiagnostics').onclick=()=>")&&
 local.includes("el('infoBackButton').onclick=()=>showInfoCategory(null)"),
 'web options cannot be decorative-only cards');
check(local.includes('.cz-tab-art svg')&&local.includes('.option-thumb svg')&&
 local.includes('.cz-detail-hidden{display:none!important}'),
 'web illustrated menu system missing functional styles');
for(const id of ['landscape','rotate','fit','pip','reconnect']){
 check(remote.includes('id="'+id+'" class="secondary"')&&
  remote.includes('class="remote-option-icon"'),
  'remote option visuals must preserve their original button id '+id);
}
check(theme.includes('android:colorAccent">#B174FF')&&
 theme.includes('android:windowBackground">#0C0918'),
 'platform theme is out of sync with the native colour palette');
console.log('PASS navigation-ui: '+count+' assertions (AURA premium native / web / remote visual UX + retained functionality)');
