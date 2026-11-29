'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=path=>fs.readFileSync(path,'utf8');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const service=read('app/src/main/java/es/cinemazero/ShareService.java');
const manifest=read('app/src/main/AndroidManifest.xml');
const browser=read('remote/watch/viewer.js');

const back=main.slice(main.indexOf('@Override public void onBackPressed()'),
  main.indexOf('private void openNavigationMenu('));
assert.match(back,/moveTaskToBack\(false\)/);
assert.match(main,/platformBackCallback=this::handleCinemaBack/);
assert.match(main,/registerOnBackInvokedCallback/);
assert.match(main,/unregisterOnBackInvokedCallback/);
assert.match(back,/if\(currentTab!=0\)\{showTab\(0\);return;\}/);
assert.match(main,/void onResume\(\)[\s\S]*?ShareService\.isRoomServing/);
assert.match(main,/void onPause\(\)[\s\S]*?ui\.removeCallbacks\(ticker\)/);
assert.doesNotMatch(main.slice(main.indexOf('@Override protected void onPause()')),
  /stopSharing\(|ACTION_STOP/);
assert.match(manifest,/android:launchMode="singleTop"/);

const notification=read('app/src/main/java/es/cinemazero/CinemaForegroundNotification.java');
assert.match(service,/notification\.show\(live\)/);
assert.match(notification,/getLaunchIntentForPackage\(service\.getPackageName\(\)\)/);
assert.match(notification,/FLAG_ACTIVITY_NEW_TASK\|Intent\.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED/);
assert.doesNotMatch(notification,/FLAG_ACTIVITY_CLEAR_TOP/);

assert.match(browser,/window\.sessionStorage\?\.setItem\(resumeKey,pin\)/);
assert.match(browser,/window\.sessionStorage\?\.removeItem\(resumeKey\)/);
assert.match(browser,/addEventListener\('pagehide',\(\)=>\{soundRequested=false;soundAuthorizedInTab=false;disconnect\(true,false,true\);\}\)/);
assert.match(browser,/addEventListener\('pageshow',[\s\S]*?maybeRecover\(\)/);
assert.match(browser,/addEventListener\('visibilitychange',[\s\S]*?maybeRecover\(\)/);
assert.match(browser,/if\(peer&&peer\.connectionState==='connected'&&!missingVideoTooLong\(\)\)/);
assert.match(browser,/let soundRequested=false, soundAuthorizedInTab=false/);
assert.match(browser,/if\(!auto\)\{soundRequested=true;soundAuthorizedInTab=true;\}/);
assert.match(browser,/video\.muted=!soundRequested/);
assert.match(browser,/disconnect\(true,true\)/);
assert(require('../quality/version.cjs').readVersion(read('app/build.gradle')).code>0);
console.log('PASS Android background task and tab-local LIVE session recovery');
