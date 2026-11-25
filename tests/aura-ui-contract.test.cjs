'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=path=>fs.readFileSync(path,'utf8');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const remote=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const native=read('app/src/main/java/es/cinemazero/NativePlayerActivity.java');
const tv=read('app/src/main/java/es/cinemazero/TvRoomActivity.java');
const room=read('app/src/main/assets/watch.html');
const webRemote=read('remote/watch/index.html');
const theme=read('app/src/main/res/values/styles.xml');
const icon=read('app/src/main/res/drawable/cinema_zero_icon.xml');
const banner=read('app/src/main/res/drawable/cinema_tv_banner.xml');
const gradle=read('app/build.gradle');

assert.match(gradle,/versionCode\s+46/);
assert.match(gradle,/versionName '3\.2\.12'/);
for(const token of [
 'CZ_BG=0xff090912','CZ_SURFACE=0xff151520','CZ_ACCENT=0xffB87AFF',
 'CZ_TEXT=0xffF8F7FE','CZ_SUCCESS=0xff59E09F'
])assert.ok(main.includes(token),'Missing AURA design token: '+token);
assert.match(main,/brand=headline\("CINEMA PRO",18\)/);
assert.match(main,/wordmark\.setSpan\(/);
assert.match(main,/headline\("Bienvenido a\\nCinema Pro",30\)/);
assert.match(main,/homePrimaryButton=watchTogether/);
assert.match(main,/watchTogether\.setOnClickListener\(v->startOneTap\(\)\)/);
for(const card of [
 'addQuickSource(sources,R.drawable.cz_art_folder,"Vídeo local",0)',
 'addQuickSource(sources,R.drawable.cz_art_link,"Enlace",1)',
 'addQuickSource(sources,R.drawable.cz_art_demo,"Demostración",2)'
])assert.ok(main.includes(card),'Missing interactive source card '+card);
assert.match(main,/quickSource\(mode\)/);
assert.match(main,/oneTapPending=true/);
assert.match(main,/showOneTapLink\(\)/);
assert.match(main,/loadDemo\(\)/);
assert.match(main,/String\[\] tabs=\{"Inicio","Salas","Actividad","Perfil"\}/);
assert.match(main,/body\.addView\(overview,body\.indexOfChild\(feature\)\+1\)/);
assert.match(main,/auraDesignSeen/);
assert.match(main,/if\(Build\.VERSION\.SDK_INT>=35\)/);
assert.match(main,/WindowInsets\.Type\.systemBars\(\)/);
assert.match(main,/inviteHeadline=headline\("¡Sala creada!",21\)/);
assert.match(main,/qrDrawer\.setVisibility\(expanded\?View\.VISIBLE:View\.GONE\)/);
assert.match(main,/setTextIfChanged\(joinCodeText,!roomActive\|\|pin\.isEmpty\(\)\?/);
assert.match(main,/CÓDIGO DE SALA/);
assert.match(main,/setTextIfChanged\(inviteHeadline,roomActive\?/);
assert.match(main,/share\.setText\("↗  Compartir invitación"\)/);
assert.match(main,/open\.setText\("⚙  Gestionar sala"\)/);
assert.match(main,/linkText\.setVisibility\(View\.GONE\)/);
assert.match(main,/qrEncoder\.execute\(\(\)->/);
assert.match(main,/if\(!isFinishing\(\)&&!isDestroyed\(\)&&invite\.equals\(qrUrl\)\)/);
assert.match(main,/row\.setMinimumHeight\(dp\(84\)\)/);
assert.match(main,/row\.setContentDescription\(name\+/);
for(const asset of ['play','home','profile','activity','folder','link','demo']){
 const xml=read('app/src/main/res/drawable/cz_art_'+asset+'.xml');
 assert.ok(xml.includes('<vector')&&xml.includes('android:pathData='),'Local art missing '+asset);
}
assert.match(remote,/ACCENT=0xffB87AFF/);
assert.match(remote,/add\(screens,text\("Enviar a un dispositivo",22/);
assert.match(remote,/castPanel\.setVisibility\(View\.GONE\)/);
assert.match(remote,/recoveryPanel\.setVisibility\(View\.VISIBLE\)/);
assert.match(remote,/recoveryPanel\.setVisibility\(View\.GONE\)/);
assert.match(remote,/recoverySteps\.setText\(sameRoom\?/);
assert.match(remote,/ConnectionRecovery\.canSwitchHost/);
assert.match(remote,/ConnectionRecovery\.delayMs/);
assert.match(remote,/secondaryPanel\.setVisibility\(View\.GONE\)/);
assert.match(remote,/secondaryPanel\.setVisibility\(View\.VISIBLE\)/);
assert.match(remote,/routesRegistered/);
assert.ok(native.includes('0xffB95BFA'),'Native player seekbar not violet');
// The approved Imperial palette replaces AURA violet in the TV receiver.
assert.match(tv,/states\.addState\(new int\[\]\{android\.R\.attr\.state_focused\},bg\(0xff79345c,0xfff088ba,12\)\)/,'TV selector must retain visible Imperial focus');
assert.match(tv,/states\.addState\(new int\[\]\{\},bg\(0xff392337,0xff966285,12\)\)/,'TV selector resting palette');
const luminance=hex=>{const rgb=hex.match(/../g).map(x=>parseInt(x,16)/255).map(x=>x<=.04045?x/12.92:((x+.055)/1.055)**2.4);return .2126*rgb[0]+.7152*rgb[1]+.0722*rgb[2];};
for(const background of ['79345c','392337'])assert.ok(1.05/(luminance(background)+.05)>=4.5,'TV selector white text contrast: '+background);
assert.ok((luminance('f088ba')+.05)/(luminance('79345c')+.05)>=3,'TV focused outline contrast');
assert.match(tv,/v\.setTextColor\(Color\.WHITE\)/,'selector uses the tested white foreground');
console.log('PASS Imperial TV selector palette, focused outline and text contrast');
assert.ok(room.includes('--void:#0c0718')&&room.includes('--violet:#ba63ff'),'Guest theater colors wrong');
assert.ok(room.includes('.btn-primary{background:linear-gradient(120deg,#ce7fff,#952de9,#7422bf)'),'Guest primary control not premium violet');
assert.ok(webRemote.includes('--bg:#0c0718')&&webRemote.includes('--accent:#b95bfa'),'Remote browser colors wrong');
assert.ok(theme.includes('#B87AFF')&&theme.includes('#090912'),'Android system theme wrong');
assert.ok(icon.includes('#B95BFA')&&banner.includes('#B95BFA'),'Launcher/TV brand mismatch');
console.log('PASS AURA premium UI contracts: hero, cards, QR, true devices, recover, phone/TV/web, low-overhead art');

assert.match(main,/sessionIntro\.setVisibility\(step==2\?View\.GONE:View\.VISIBLE\)/);
assert.match(main,/headline\("Ponle nombre\\na tu sala",22\)/);
assert.match(main,/styleRoomAction\(start,true,50\)/);
assert.match(main,/pinLabels\.addView\(joinCodeText/);
assert.match(main,/ClipData\.newPlainText\("Código de sala",pin\)/);
assert.match(main,/setTextIfChanged\(joinCodeText,!roomActive\|\|pin\.isEmpty\(\)\?"—":pin\)/);
assert.match(main,/inviteShareAction\.setEnabled\(currentRoomUrl!=null\)/);
assert.match(main,/invitePlaybackAction\.setEnabled\(roomActive&&ownerRoomUrl!=null\)/);
assert.match(main,/inviteMark\.setState\(visual\)/);
assert.match(main,/boolean checked=state==1\|\|state==2/);
assert.match(main,/mark\.lineTo\(17,-15\)/);
assert.match(main,/canvas\.drawCircle\(0,0,46,paint\)/);
assert.match(main,/styleInviteAction\(share,true,48,R\.drawable\.cz_invite_share\)/);
assert.match(main,/styleInviteAction\(openOwnerPlayback,false,46,R\.drawable\.cz_invite_play\)/);
assert.match(main,/styleInviteAction\(open,false,46,R\.drawable\.cz_invite_manage\)/);
assert.match(main,/LinearLayout extras=panel\(sessionSteps\[2\]\)/);
assert.match(main,/linkText\.setVisibility\(View\.VISIBLE\)/);
assert.match(main,/shareFromRoom\.setOnClickListener\(v->startGuidedScreenShare\(\)\)/);
assert.match(main,/if\(currentRoomUrl!=null\)qrDisclosure\.performClick\(\)/);
assert.match(main,/inviteQrDrawer\.setVisibility\(View\.GONE\)/);
assert.match(main,/inviteStartRequestedAt=SystemClock\.elapsedRealtime\(\)/);
assert.match(main,/inviteReturnAction\.setVisibility\(visual==0\|\|visual==3\?View\.VISIBLE:View\.GONE\)/);
console.log('PASS reference room cards, real PIN and state-dependent actions');

assert.match(main,/invitePinCard\.setVisibility\(roomActive&&!pin\.isEmpty\(\)\?View\.VISIBLE:View\.GONE\)/);
assert.match(main,/inviteShareAction\.setVisibility\(inviteLinkReady\?View\.VISIBLE:View\.GONE\)/);
assert.match(main,/invitePlaybackAction\.setVisibility\(inviteOwnerReady\?View\.VISIBLE:View\.GONE\)/);
assert.match(main,/inviteProgressRow\.setVisibility\(preparing\|\|roomActive&&!inviteLinkReady\?View\.VISIBLE:View\.GONE\)/);
assert.match(main,/DynamicDrawableSpan\.ALIGN_CENTER/);
assert.match(remote,/new LinearLayout\.LayoutParams\(0,-1,1\)/);
assert.match(remote,/R\.drawable\.cz_skip_back/);
assert.match(remote,/minus\.setOnClickListener\(v->seek\(-15\)\)/);
assert.match(remote,/plus\.setOnClickListener\(v->seek\(15\)\)/);
assert.match(remote,/ownerOptions\.setVisibility\(expand\?View\.VISIBLE:View\.GONE\)/);
console.log('PASS compact native empty states, owner wrapping and genuine skip actions');
