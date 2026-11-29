'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
const read=path=>fs.readFileSync(path,'utf8');
const manifest=read('app/src/main/AndroidManifest.xml');
const app=read('app/src/main/java/es/cinemazero/CinemaApplication.java');
const diagnostics=read('app/src/main/java/es/cinemazero/CrashDiagnostics.java');
const remote=read('app/src/main/java/es/cinemazero/RemoteControlActivity.java');
const service=read('app/src/main/java/es/cinemazero/ShareService.java');

// Capture early activity failures before its first onCreate line is executed.
assert.match(manifest,/<application[\s\S]*?android:name="\.CinemaApplication"/);
assert.match(app,/extends Application/);
assert.match(app,/CrashDiagnostics\.install\(this\)/);
assert.match(diagnostics,/Thread\.setDefaultUncaughtExceptionHandler/);
assert.match(diagnostics,/original\.uncaughtException\(thread,error\)/);
assert.doesNotMatch(diagnostics,/getMessage\(\)/);

// Error panel must remain inert when Android resumes the Activity and
// delayed Cast / HTTP callbacks arrive after partial initialization.
assert.match(remote,/private volatile boolean uiReady;/);
assert.match(remote,/active=uiReady&&!isFinishing\(\)&&!isDestroyed\(\)/);
assert.match(remote,/if\(active&&uiReady\)try\{/);
assert.match(remote,/if\(!active\|\|!uiReady\|\|isFinishing\(\)\|\|isDestroyed\(\)\)return false;/);
assert.match(remote,/if\(active&&uiReady\)\{\s*feedback\.setText\(message\)/);
assert.match(remote,/if\(!active\|\|!uiReady\|\|isFinishing\(\)\|\|isDestroyed\(\)\|\|mediaRouter==null/);

// Foreground-service shutdown must not turn a late room action into an
// uncaught RejectedExecutionException on the Android main thread.
assert.match(service,/try\{tasks\.execute\(\(\) -> \{/);
assert.match(service,/Room creation ignored during service shutdown/);
assert.match(service,/return START_NOT_STICKY;/);
assert.match(service,/CinemaLiveFinalCleanup/);
assert.match(service,/CinemaRoomFinalCleanup/);
const preparation=read('app/src/main/java/es/cinemazero/CinemaRoomPreparation.java');
assert.match(preparation,/HLS\.js bundle unavailable; continuing with other formats/);
assert.match(preparation,/catch\(java\.io\.FileNotFoundException decoderMissing\)/);
assert.match(service,/CinemaRoomPreparation\.prepare\(/);
assert(require('../quality/version.cjs').readVersion(read('app/build.gradle')).code>0);
console.log('PASS startup crash containment: Application handler, inert native fallback, service queue shutdown');
