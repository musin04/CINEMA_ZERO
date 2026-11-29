'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
const remote=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const service=read('app/src/main/java/es/cinemazero/ShareService.java');
const main=read('app/src/main/java/es/cinemazero/MainActivity.java');
const crashes=read('app/src/main/java/es/cinemazero/CrashDiagnostics.java');
const manifest=read('app/src/main/AndroidManifest.xml');
const styles=read('app/src/main/res/values/styles.xml');
const gradle=read('app/build.gradle');

assert.match(manifest,/<activity android:name="\.RemoteControlActivity"[\s\S]*?android:theme="@style\/CinemaRemoteTheme"/);
assert.match(styles,/<style name="CinemaRemoteTheme" parent="Theme\.AppCompat\.DayNight\.NoActionBar">/);
assert.match(gradle,/implementation 'androidx\.appcompat:appcompat:1\.7\.1'/);
assert.match(remote,/private void prepareCastOnDemand\(\)/);
assert.match(remote,/enableCast\.setOnClickListener\(v->prepareCastOnDemand\(\)\)/);
const bootstrap=remote.split('private void buildUi(){')[1].split('private void prepareCastOnDemand(){')[0];
assert.ok(bootstrap,'Native controller bootstrap must exist');
assert.doesNotMatch(bootstrap,/new MediaRouteButton\(this\)/,
    'Cast button is optional and cannot crash the initial owner controller');
assert.doesNotMatch(bootstrap,/\binitCastFramework\(\);/,
    'Cast framework must initialize only after the user requests it');
assert.match(remote,/try\s*\{\s*buildUi\(\);\s*uiReady=true;/);
assert.match(remote,/catch\(RuntimeException\|LinkageError broken\)/);
assert.match(remote,/private void showSafeControllerFailure\(Throwable broken\)/);
assert.match(remote,/Copiar diagnóstico del error/);
assert.match(remote,/if\(uiReady\)\{/);
assert.match(remote,/if\(castSetupRequested\)try\{/);
assert.match(service,/RoomRecoveryPolicy\.canTry\(now,started,attempts\)/);
assert.match(service,/\.putInt\("recoveryAttempts",recovering\?/);
assert.match(service,/\.putLong\("recoveryWindowStarted",recovering\?/);
assert.match(main,/private void openEcosystem\(\)/);
const navigation=read('app/src/main/java/es/cinemazero/CinemaEcosystemNavigation.java');
assert.match(main,/ecosystemNavigation\.openEcosystem\(\)/);
const ownerRoute=navigation.split('void openEcosystem(){')[1].split('void openTabletCompanion(){')[0];
assert.match(ownerRoute,/new Intent\(activity,RemoteControlActivity\.class\)/);
assert.doesNotMatch(ownerRoute,/Intent\.ACTION_VIEW/,
    'Room management must never fall back to Chrome');
assert.match(main,/CrashDiagnostics\.install\(getApplicationContext\(\)\)/);
assert.match(service,/CrashDiagnostics\.install\(getApplicationContext\(\)\)/);
const settings=read('app/src/main/java/es/cinemazero/CinemaSettingsView.java');
assert.match(settings,/Copiar diagnóstico del último cierre/);
assert.match(crashes,/Thread\.setDefaultUncaughtExceptionHandler/);
assert.match(crashes,/original\.uncaughtException\(thread,error\)/);
assert.doesNotMatch(crashes,/getMessage\(\)/,
    'Do not save private invite URL or secrets through exception text');
assert.match(service,/putBoolean\("resumeRoom",false\)/);
assert(require('../quality/version.cjs').readVersion(gradle).code>0);

console.log('PASS owner remote: AppCompat isolation, lazy Cast, nonfatal native UI and bounded service recovery');
