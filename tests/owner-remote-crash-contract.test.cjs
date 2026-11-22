'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=p=>fs.readFileSync(p,'utf8');
const remote=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const service=read('app/src/main/java/es/cinemazero/ShareService.java');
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
assert.match(service,/putBoolean\("resumeRoom",false\)/);
assert.match(gradle,/versionCode 39/);
assert.match(gradle,/versionName '3\.2\.5'/);
console.log('PASS owner remote: AppCompat isolation, lazy Cast, nonfatal native UI and bounded service recovery');
