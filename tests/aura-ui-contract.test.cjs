'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=path=>fs.readFileSync(path,'utf8');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const hero=read('app/src/main/java/es/cinemazero/CinemaArtworkView.java');
const remote=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const native=read('app/src/main/java/es/cinemazero/NativePlayerActivity.java');
const tv=read('app/src/main/java/es/cinemazero/TvRoomActivity.java');
const room=read('app/src/main/assets/watch.html');
const webRemote=read('remote/watch/index.html');
const theme=read('app/src/main/res/values/styles.xml');
const icon=read('app/src/main/res/drawable/cinema_zero_icon.xml');
const banner=read('app/src/main/res/drawable/cinema_tv_banner.xml');
const gradle=read('app/build.gradle');

assert.match(gradle,/versionCode\s+45/);
assert.match(gradle,/versionName '3\.2\.11'/);
for(const token of [
 'CZ_BG=0xff0C0718','CZ_SURFACE=0xff19112B','CZ_ACCENT=0xffB95BFA',
 'CZ_TEXT=0xffF8F1FF','CZ_SUCCESS=0xff59E09F'
])assert.ok(main.includes(token),'Missing AURA design token: '+token);
assert.match(main,/brand=headline\("CINEMA ZERO",18\)/);
assert.match(main,/wordmark\.setSpan\(/);
assert.match(main,/new CinemaArtworkView\(this\)/);
assert.match(main,/headline\("Ver juntos",28\)/);
assert.match(main,/homePrimaryButton=watchTogether/);
assert.match(main,/watchTogether\.setOnClickListener\(v->startOneTap\(\)\)/);
for(const card of [
 'quickSourceTile(R.drawable.cz_art_folder,"Vídeo local",0)',
 'quickSourceTile(R.drawable.cz_art_link,"Enlace",1)',
 'quickSourceTile(R.drawable.cz_art_demo,"Demostración",2)'
])assert.ok(main.includes(card),'Missing interactive source card '+card);
assert.match(main,/quickSource\(mode\)/);
assert.match(main,/oneTapPending=true/);
assert.match(main,/showOneTapLink\(\)/);
assert.match(main,/loadDemo\(\)/);
assert.match(main,/String\[\] tabs=\{"Inicio","Salas","Compartir","Ajustes"\}/);
assert.match(main,/body\.addView\(overview,body\.indexOfChild\(feature\)\+1\)/);
assert.match(main,/auraDesignSeen/);
assert.match(main,/if\(Build\.VERSION\.SDK_INT>=35\)/);
assert.match(main,/WindowInsets\.Type\.systemBars\(\)/);
assert.match(main,/inviteHeadline=headline\("¡Sala creada!",25\)/);
assert.match(main,/qrDrawer\.setVisibility\(View\.VISIBLE\)/);
assert.match(main,/joinCodeText\.setText\(!roomActive\|\|pin\.isEmpty\(\)\?/);
assert.match(main,/CÓDIGO DE SALA/);
assert.match(main,/inviteHeadline\.setText\(roomActive\?/);
assert.match(main,/share\.setText\("↗  Compartir invitación"\)/);
assert.match(main,/open\.setText\("⚙  Gestionar sala"\)/);
assert.match(main,/linkText\.setVisibility\(View\.GONE\)/);
assert.match(main,/qrEncoder\.execute\(\(\)->/);
assert.match(main,/if\(!isFinishing\(\)&&!isDestroyed\(\)&&invite\.equals\(qrUrl\)\)/);
assert.match(hero,/extends View/);
assert.match(hero,/onDraw\(Canvas real\)/);
assert.match(hero,/Canvas|drawRoundRect/);
assert.match(hero,/setImportantForAccessibility\(IMPORTANT_FOR_ACCESSIBILITY_NO\)/);
assert.ok(!/https?:\/\//.test(hero),'Cinema illustration must not request remote images');
for(const asset of ['play','home','profile','activity','folder','link','demo']){
 const xml=read('app/src/main/res/drawable/cz_art_'+asset+'.xml');
 assert.ok(xml.includes('<vector')&&xml.includes('android:pathData='),'Local art missing '+asset);
}
assert.match(remote,/ACCENT=0xffB95BFA/);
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
assert.ok(theme.includes('#B95BFA')&&theme.includes('#0C0718'),'Android system theme wrong');
assert.ok(icon.includes('#B95BFA')&&banner.includes('#B95BFA'),'Launcher/TV brand mismatch');
console.log('PASS AURA premium UI contracts: hero, cards, QR, true devices, recover, phone/TV/web, low-overhead art');
