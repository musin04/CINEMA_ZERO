'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=path=>fs.readFileSync(path,'utf8');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const invitation=read('app/src/main/java/es/cinemazero/CinemaInvitationView.java');
const home=read('app/src/main/java/es/cinemazero/CinemaHomeView.java');
const design=read('app/src/main/java/es/cinemazero/CinemaUiFactory.java');
const qr=read('app/src/main/java/es/cinemazero/CinemaQrController.java');
const seal=read('app/src/main/java/es/cinemazero/InviteSeal.java');
const remote=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const ownerDesign=read('app/src/main/java/es/cinemazero/CinemaOwnerDesign.java');
const roomCreation=read('app/src/main/java/es/cinemazero/CinemaRoomCreationView.java');
const native=read('app/src/main/java/es/cinemazero/NativePlayerActivity.java');
const tv=read('app/src/main/java/es/cinemazero/TvRoomActivity.java');
const room=read('app/src/main/assets/watch.html');
const webRemote=read('remote/watch/index.html');
const theme=read('app/src/main/res/values/styles.xml');
const icon=read('app/src/main/res/drawable/cinema_zero_icon.xml');
const banner=read('app/src/main/res/drawable/cinema_tv_banner.xml');
const gradle=read('app/build.gradle');

assert(require('../quality/version.cjs').readVersion(gradle).code>0);

for(const token of [
 'CZ_BG=0xff0C0918','CZ_SURFACE=0xff14102E','CZ_ACCENT=0xffB174FF',
 'CZ_TEXT=0xffFAF6FF','CZ_SUCCESS=0xff59E09F'
])assert.ok(design.includes(token),'Missing AURA design token: '+token);
assert.match(main,/brand=headline\("CINEMA PRO",18\)/);
assert.match(main,/wordmark\.setSpan\(/);
assert.match(home,/headline\("Bienvenido a\\nCinema Pro",30\)/);
assert.match(home,/homePrimaryButton=watchTogether/);
assert.match(home,/watchTogether\.setOnClickListener\(v->actions\.startOneTap\(\)\)/);
assert.match(main,/MainActivity\.this\.startOneTap\(\)/);
assert.match(main,/homePrimaryButton=homeFeature\.primary/);
for(const card of [
 'addQuickSource(sources,R.drawable.cz_art_folder,"Vídeo local",0)',
 'addQuickSource(sources,R.drawable.cz_art_link,"Enlace",1)',
 'addQuickSource(sources,R.drawable.cz_art_demo,"Demostración",2)'
])assert.ok(home.includes(card),'Missing interactive source card '+card);
assert.match(home,/actions\.quickSource\(mode\)/);
assert.match(main,/MainActivity\.this\.quickSource\(mode\)/);
assert.match(main,/oneTapPending=true/);
assert.match(main,/showOneTapLink\(\)/);
assert.match(main,/loadDemo\(\)/);
assert.match(main,/String\[\] tabs=\{"Inicio","Salas","Actividad","Perfil"\}/);
assert.match(home,/body\.addView\(overview,body\.indexOfChild\(feature\)\+1\)/);
assert.match(main,/auraDesignSeen/);
assert.match(main,/if\(Build\.VERSION\.SDK_INT>=35\)/);
assert.match(main,/WindowInsets\.Type\.systemBars\(\)/);
assert.match(invitation,/inviteHeadline=headline\("¡Sala creada!",21\)/);
assert.match(roomCreation,/qrDrawer\.setVisibility\(expanded\?View\.VISIBLE:View\.GONE\)/);
assert.match(invitation,/setTextIfChanged\(joinCodeText,!roomActive\|\|pin\.isEmpty\(\)\?/);
assert.match(invitation,/CÓDIGO DE SALA/);
assert.match(invitation,/setTextIfChanged\(inviteHeadline,roomActive\?/);
assert.match(invitation,/share\.setText\("↗  Compartir invitación"\)/);
assert.match(invitation,/open\.setText\("⚙  Gestionar sala"\)/);
assert.match(invitation,/linkText\.setVisibility\(View\.GONE\)/);
assert.match(qr,/qrEncoder\.execute\(\(\)->/);
assert.match(qr,/if\(!closed&&requested==revision&&invite\.equals\(qrUrl\)\)/);
assert.match(home,/row\.setMinimumHeight\(dp\(84\)\)/);
assert.match(home,/row\.setContentDescription\(name\+/);
for(const asset of ['play','home','profile','activity','folder','link','demo']){
 const xml=read('app/src/main/res/drawable/cz_art_'+asset+'.xml');
 assert.ok(xml.includes('<vector')&&xml.includes('android:pathData='),'Local art missing '+asset);
}
assert.match(remote,/ACCENT=0xffB174FF/);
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
assert.ok(tv.includes('0xffB95BFA'),'TV selector not violet');
assert.ok(room.includes('--void:#0c0718')&&room.includes('--violet:#ba63ff'),'Guest theater colors wrong');
assert.ok(room.includes('.btn-primary{background:linear-gradient(120deg,#ce7fff,#952de9,#7422bf)'),'Guest primary control not premium violet');
assert.ok(webRemote.includes('--bg:#0c0718')&&webRemote.includes('--accent:#b95bfa'),'Remote browser colors wrong');
assert.ok(theme.includes('#B174FF')&&theme.includes('#0C0918'),'Android system theme wrong');
assert.ok(icon.includes('#B95BFA')&&banner.includes('#B95BFA'),'Launcher/TV brand mismatch');
console.log('PASS AURA premium UI contracts: hero, cards, QR, true devices, recover, phone/TV/web, low-overhead art');

assert.match(main,/sessionIntro\.setVisibility\(step==2\?View\.GONE:View\.VISIBLE\)/);
assert.match(roomCreation,/headline\("Ponle nombre\\na tu sala",22\)/);
assert.match(roomCreation,/styleRoomAction\(start,true,50\)/);
assert.match(invitation,/pinLabels\.addView\(joinCodeText/);
assert.match(invitation,/ClipData\.newPlainText\("Código de sala",pin\)/);
assert.match(invitation,/setTextIfChanged\(joinCodeText,!roomActive\|\|pin\.isEmpty\(\)\?"—":pin\)/);
assert.match(invitation,/inviteShareAction\.setEnabled\(currentRoomUrl!=null\)/);
assert.match(invitation,/invitePlaybackAction\.setEnabled\(roomActive&&ownerRoomUrl!=null\)/);
assert.match(invitation,/inviteMark\.setState\(visual\)/);
assert.match(seal,/boolean checked=state==1\|\|state==2/);
assert.match(seal,/mark\.lineTo\(17,-15\)/);
assert.match(seal,/canvas\.drawCircle\(0,0,46,paint\)/);
assert.match(invitation,/styleInviteAction\(share,true,48,R\.drawable\.cz_invite_share\)/);
assert.match(invitation,/styleInviteAction\(openOwnerPlayback,false,46,R\.drawable\.cz_invite_play\)/);
assert.match(invitation,/styleInviteAction\(open,false,46,R\.drawable\.cz_invite_manage\)/);
assert.match(invitation,/LinearLayout extras=panel\(parent\)/);
assert.match(main,/invitationView\.build\(sessionSteps\[2\],/);
assert.match(invitation,/linkText\.setVisibility\(View\.VISIBLE\)/);
assert.match(invitation,/shareFromRoom\.setOnClickListener\(v->actions\.startGuidedScreenShare\(\)\)/);
assert.match(invitation,/if\(actions\.currentRoomUrl\(\)!=null\)qrDisclosure\.performClick\(\)/);
assert.match(invitation,/inviteQrDrawer\.setVisibility\(View\.GONE\)/);
assert.match(main,/inviteStartRequestedAt=SystemClock\.elapsedRealtime\(\)/);
assert.match(invitation,/inviteReturnAction\.setVisibility\(visual==0\|\|visual==3\?View\.VISIBLE:View\.GONE\)/);
console.log('PASS reference room cards, real PIN and state-dependent actions');

assert.match(invitation,/invitePinCard\.setVisibility\(roomActive&&!pin\.isEmpty\(\)\?View\.VISIBLE:View\.GONE\)/);
assert.match(invitation,/inviteShareAction\.setVisibility\(inviteLinkReady\?View\.VISIBLE:View\.GONE\)/);
assert.match(invitation,/invitePlaybackAction\.setVisibility\(inviteOwnerReady\?View\.VISIBLE:View\.GONE\)/);
assert.match(invitation,/inviteProgressRow\.setVisibility\(preparing\|\|roomActive&&!inviteLinkReady\?View\.VISIBLE:View\.GONE\)/);
assert.match(design,/DynamicDrawableSpan\.ALIGN_CENTER/);
assert.match(ownerDesign,/new LinearLayout\.LayoutParams\(0,-1,1\)/);
assert.match(remote,/design\.pair\(parent,a,b\)/);
assert.match(remote,/R\.drawable\.cz_skip_back/);
assert.match(remote,/minus\.setOnClickListener\(v->seek\(-15\)\)/);
assert.match(remote,/plus\.setOnClickListener\(v->seek\(15\)\)/);
assert.match(remote,/ownerOptions\.setVisibility\(expand\?View\.VISIBLE:View\.GONE\)/);
console.log('PASS compact native empty states, owner wrapping and genuine skip actions');
