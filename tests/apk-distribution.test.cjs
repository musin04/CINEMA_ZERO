'use strict';
const assert=require('node:assert/strict');
const fs=require('node:fs');
// Git for Windows can check out tracked text as CRLF. Contracts operate on
// canonical line endings so mutations and multiline guards run on every OS.
const normalizeText=text=>text.replace(/\r\n/g,'\n');
const read=path=>normalizeText(fs.readFileSync(path,'utf8'));

const gradle=read('app/build.gradle');
const ci=read('.github/workflows/apk.yml');
const attributes=read('.gitattributes');
assert.match(attributes,/^\* text=auto eol=lf$/m);
assert.match(attributes,/^\*\.bat text eol=crlf$/m);
assert.match(attributes,/^\*\.jar -text$/m);
assert.match(ci,/\n  windows-contracts:\n/);
const windowsJob=ci.slice(ci.indexOf('\n  windows-contracts:'));
assert.match(windowsJob,/runs-on: windows-latest/);
assert.match(windowsJob,/node-version: '26\.13\.0'/);
assert.match(windowsJob,/git config --global core\.autocrlf true/);
assert.match(windowsJob,/CHROME_BIN/);
assert.match(windowsJob,/run: node quality\/verify\.cjs --candidate/);
const publisher=read('.github/workflows/release-apk.yml');
const sign=read('.github/workflows/sign-release.yml');
const {readVersion}=require('../quality/version.cjs');
const version=readVersion(gradle);
// Independent version progression gate for the current candidate; other contracts use the same parser.
assert.deepEqual(version,{name:'3.2.13',code:47});
assert.deepEqual(readVersion("versionName '4.1.0'\nversionCode 46\n"),{name:'4.1.0',code:46});
for(const bad of ["versionCode 0\nversionName '4.1.0'", "versionCode 46\nversionCode 47\nversionName '4.1.0'", "versionCode 46\nversionName '04.1.0'"])assert.throws(()=>readVersion(bad));
for(const workflow of [ci,read('codemagic.yaml')]){assert(workflow.includes('node quality/version.cjs code'));assert(workflow.includes('node quality/version.cjs name'));}
assert(ci.includes('dist-ci/QUALITY-REPORT.json')&&ci.includes('dist-ci/BUILD-INFO.txt'),'CI provenance retained');
assert.match(gradle,/providers\.gradleProperty\('cinemaAbiSplits'\)/);
assert.match(gradle,/universalApk true/);
for(const arch of ['arm64-v8a','armeabi-v7a','x86','x86_64']) {
  assert.ok(gradle.includes(arch),'Missing supported ABI '+arch);
}
assert.match(gradle,/minifyEnabled true/);
assert.match(gradle,/shrinkResources true/);
assert.ok(fs.existsSync('app/proguard-rules.pro'));
assert.match(read('app/proguard-rules.pro'),/org\.webrtc/);
assert.match(ci,/-PcinemaAbiSplits=true :app:assembleDebug/);
assert.match(ci,/APK_BYTES universal=/);
assert.match(ci,/app-universal-debug\.apk/);
assert.match(ci,/app-arm64-v8a-debug\.apk/);
assert.match(ci,/app-armeabi-v7a-debug\.apk/);
assert.match(ci,/app-x86_64-debug\.apk/);
assert.match(ci,/apksigner|APKSIGNER/);
assert.match(ci,/assembleRelease/);
assert.match(ci,/app-release-unsigned\.apk/);
assert.match(publisher,/Automatic debug publication disabled/);
assert.match(publisher,/exit 1/);
assert.doesNotMatch(publisher,/contents: write|gh release create|upload-artifact/);
assert.match(sign,/:app:assembleRelease/);
assert.ok(!sign.includes('cinemaAbiSplits=true'),'Signing workflow must stay universal');
assert.match(ci,/cp \.quality-report\.json dist-ci\/QUALITY-REPORT\.json/);
assert.doesNotMatch(ci,/contents: write|direct-beta:|publish_direct|path: dist-ci\//);
assert.match(sign,/github\.ref == 'refs\/heads\/main'/);
assert.match(sign,/NEXUS_SIGNER_SHA256/);
const signedVerifier=read('quality/verify-signed-apk.sh'),rehearsal=read('quality/rehearse-signed-release.sh');
assert.match(sign,/bash quality\/verify-signed-apk\.sh/);
assert.match(signedVerifier,/--print-certs/);
assert.match(signedVerifier,/Verified using v2 scheme/);
assert.match(signedVerifier,/certificate SHA-256 digest/);
assert.match(signedVerifier,/package: name='es\.cinemazero'/);
assert.match(ci,/bash quality\/rehearse-signed-release\.sh app\/build\/outputs\/apk\/release\/app-release-unsigned\.apk/);
assert.match(rehearsal,/Wrong signer accepted/);
assert.match(rehearsal,/Wrong version accepted/);
assert.match(rehearsal,/Tampered signature accepted/);
assert.match(rehearsal,/openssl rand -hex 24/);
assert.doesNotMatch(rehearsal,/NEXUS_KEYSTORE|upload-artifact|gh release/);
const upgrade=read('quality/rehearse-emulator-upgrade.sh'),instrumentation=read('.github/workflows/android-instrumentation.yml');
assert.match(instrumentation,/bash quality\/rehearse-emulator-upgrade\.sh/);
assert.match(upgrade,/git diff --exit-code -- app\/build\.gradle/);
assert.match(upgrade,/emulator-\[0-9\]/);
assert.match(rehearsal,/INSTALL_FAILED_UPDATE_INCOMPATIBLE/);
assert.match(rehearsal,/INSTALL_FAILED_VERSION_DOWNGRADE/);
assert.match(rehearsal,/install -r "\$work\/a\.apk"/);
assert.match(sign,/BUILD-INFO\.txt/);
const {candidateTag,verifyReport}=require('../quality/release-policy.cjs');
const crypto=require('node:crypto'),raw=read('quality/contracts.json'),manifest=JSON.parse(raw),sha='a'.repeat(40);
const report={schema:1,commit:sha,mode:'candidate',automated:'passed',productionCertified:false,contractDigest:crypto.createHash('sha256').update(raw).digest('hex'),passed:manifest.groups.flatMap(g=>['java','js'].flatMap(kind=>g[kind].map(name=>({group:g.id,kind,name})))),physicalEvidence:manifest.physicalEvidence.map(id=>({id,status:'not_verified'}))};
assert.equal(candidateTag(version.name,sha),'v'+version.name+'-beta.'+sha);
assert(verifyReport(report,raw,sha));
for(const invalid of [{...report,commit:'b'.repeat(40)},{...report,mode:'release'},{...report,contractDigest:'bad'},{...report,passed:report.passed.slice(1)},{...report,physicalEvidence:[]},{...report,productionCertified:true}])assert.throws(()=>verifyReport(invalid,raw,sha));
assert.throws(()=>candidateTag('invalid',sha));
console.log('APK distribution contracts PASS (universal, ARM64, ARM32, R8, signing, hashes, immutable beta and evidence)');

const updater=read('app/src/main/java/es/cinemazero/CinemaUpdateActivity.java'),manifestXml=read('app/src/main/AndroidManifest.xml');
for(const contract of ['setInstanceFollowRedirects(false)','MessageDigest.getInstance("SHA-256")','getPackageArchiveInfo','FLAG_DEBUGGABLE','getApkContentsSigners','canRequestPackageInstalls','version(candidate)<=version(current)','expectedName.equals(candidate.versionName)','new ScrollView(this)'])assert(updater.includes(contract),'missing updater safeguard '+contract);
assert.match(updater,/static final ImportCancellationBudget workers/);
assert.match(updater,/workers\.tryStartImport\(/);
assert.match(updater,/work\.io\.attach\(\(\)->\{/);
assert.match(updater,/connection\.getAndSet\(null\)/);
assert.match(updater,/if\(work!=null\)work\.cancel\(\)/);
assert(manifestXml.includes('android:name=".CinemaUpdateActivity" android:exported="false"'));
assert(manifestXml.includes('android:authorities="${applicationId}.updates" android:exported="false"'));
assert.match(read('app/src/main/res/xml/cinema_update_paths.xml'),/<cache-path name="verified_updates" path="cinema-updates\/"\s*\/>/);
assert(read('app/src/main/java/es/cinemazero/CinemaSettingsView.java').includes('CinemaUpdateActivity.class'));
assert(read('app/src/main/java/es/cinemazero/MainActivity.java').includes('settingsView.build(optionsPage)'));

const direct=read('.github/workflows/candidate-direct.yml');
assert.match(direct,/Public debug publication disabled/);
assert.match(direct,/exit 1/);
assert.doesNotMatch(direct,/contents: write|gh release create|upload-artifact|pull_request_target/);
// Every upload must have an explicit allowlist; diagnostic reports never
// grant permission to upload an installable APK, key, or arbitrary directory.
function verifyCiUploads(workflow){
 workflow=normalizeText(workflow);
 // Delimit both steps and jobs; a subsequent Windows job is not part of an upload.
 const uploads=workflow.split(/^(?:      - (?=name:|uses:)|  [a-zA-Z0-9_-]+:\s*$)/m).filter(step=>step.includes('uses: actions/upload-artifact@'));
 assert.equal(uploads.length,2,'only verification and Lint reports may be uploaded');
 const expected={
  'CINEMA-PRO-LINT-FAILURES':['app/build/reports/lint-results-*'],
  'CINEMA-PRO-QUALITY-EVIDENCE':['dist-ci/QUALITY-REPORT.json','dist-ci/BUILD-INFO.txt','quality-jvm/build/reports/jacoco/']
 };
 const seen=new Set();
 for(const step of uploads){
  const name=step.match(/^          name: (\S+)$/m)?.[1];
  assert(Object.hasOwn(expected,name)&&!seen.has(name),'unknown or duplicate artifact '+name);
  seen.add(name);
  const match=step.match(/^          path: (.*)$/m);
  assert(match,'missing upload paths');
  const paths=match[1]==='|'?step.slice(match.index+match[0].length).split('\n').slice(1).filter((line,i,lines)=>/^ {12}\S/.test(line)&&lines.slice(0,i).every(l=>/^ {12}\S/.test(l))).map(line=>line.trim()):[match[1]];
  assert.deepEqual(paths,expected[name],'artifact path allowlist changed');
  assert.equal((step.match(/^          path:/gm)||[]).length,1);
  assert.doesNotMatch(step,/\.apk|\.jks|\.keystore/i);
  if(name==='CINEMA-PRO-LINT-FAILURES'){
   assert.match(step,/^        if: failure\(\) && steps\.android_lint\.outcome == 'failure'$/m);
  }
 }
 assert.equal(seen.size,2);
}
const uploadMutations=[
 ['broad lint path','          path: app/build/reports/lint-results-*','          path: app/build/outputs/'],
 ['installable APK','            dist-ci/BUILD-INFO.txt','            app-release.apk'],
 ['duplicate artifact name','CINEMA-PRO-LINT-FAILURES','CINEMA-PRO-QUALITY-EVIDENCE'],
 ['unconditional lint upload',"if: failure() && steps.android_lint.outcome == 'failure'\n        uses:",'if: always()\n        uses:'],
 ['extra build outputs','            dist-ci/BUILD-INFO.txt','            dist-ci/BUILD-INFO.txt\n            app/build/outputs/']
];
for(const lineEnding of ['\n','\r\n']){
 const encode=text=>normalizeText(text).replace(/\n/g,lineEnding);
 const original=encode(ci);
 verifyCiUploads(original);
 for(const [name,needle,replacement] of uploadMutations){
  const unsafe=original.replace(encode(needle),encode(replacement));
  assert.notEqual(unsafe,original,'mutation did not alter workflow: '+name);
  assert.throws(()=>verifyCiUploads(unsafe),'unsafe artifact configuration accepted: '+name);
 }
}
console.log('PASS public CI upload allowlist and 5 unsafe mutations on LF and CRLF');
for(const workflow of [ci,publisher,sign,direct])for(const line of workflow.split('\n').filter(l=>l.trim().startsWith('uses:')||l.trim().startsWith('- uses:')))if(!line.includes('uses: ./'))assert(/@[a-f0-9]{40}(?:\s|$)/.test(line),'unpinned action '+line);
for(const workflow of [ci,sign]){
 assert(workflow.includes('node quality/verify-gradle-wrapper.cjs'));
 assert(workflow.includes('./gradlew --no-daemon :app:lintDebug :app:lintRelease'));
 assert(!workflow.includes("gradle-version: '8.11.1'"));
}
assert.match(sign,/environment: production-signing/);
assert.match(signedVerifier,/Refusing a debuggable production APK/);
assert(sign.indexOf(':app:lintDebug')<sign.indexOf('Validate legitimate signing secrets'),'lint must run before signing secrets');

 // Private beta is a template, never a public workflow or a production signer.
const beta=read('distribution/private-beta/workflow.yml');
const setup=read('scripts/setup-private-beta.ps1');
assert(!fs.existsSync('.github/workflows/private-beta.yml'));
assert.match(beta,/github\.repository == 'musin04\/CINEMA-PRO-BETA' && github\.event\.repository\.private == true/);
assert.equal((beta.match(/gh api "repos\/\$GITHUB_REPOSITORY" --jq \.private/g)||[]).length,5);
assert.match(beta,/head_sha==\$sha and \.head_branch==\$branch and \.event=="pull_request"/);
assert.match(beta,/\.status=="completed" and \.conclusion=="success"/);
assert.match(beta,/CINEMA PRO \| Android instrumentation/);
assert.match(beta,/CINEMA PRO \| LAN browser matrix/);
assert.match(beta,/CINEMA PRO \| Extended browser and dependency acceptance/);
assert.match(beta,/CINEMA ZERO \| Android CI/);
assert.match(beta,/persist-credentials: false/);
const betaBuild=beta.slice(beta.indexOf('  build:\n'),beta.indexOf('  publish:\n'));
const betaPublish=beta.slice(beta.indexOf('  publish:\n'));
assert.match(betaBuild,/contents: read/);
// Inspect GitHub expressions rather than filenames such as scan-git-secrets.sh.
function verifyBetaBuildPermissions(job){
 assert.doesNotMatch(job,/contents:\s*write|gh release create|\$\{\{[^}\r\n]*\bsecrets\b/i);
}
verifyBetaBuildPermissions(betaBuild);
for(const [needle,replacement] of [
 ['contents: read','contents: write'],
 ['GH_TOKEN: $'+'{{ github.token }}','GH_TOKEN: $'+'{{ secrets.BETA_PASSWORD }}'],
 ['GH_TOKEN: $'+'{{ github.token }}',"GH_TOKEN: $"+ "{{ secrets['BETA_PASSWORD'] }}"],
 ['bash quality/scan-git-secrets.sh','gh release create unsafe']
]){
 const unsafe=betaBuild.replace(needle,replacement);
 assert.notEqual(unsafe,betaBuild,'private beta mutation must change the build job');
 assert.throws(()=>verifyBetaBuildPermissions(unsafe),'unsafe private beta build accepted');
}
assert.match(betaPublish,/contents: write/);
assert.doesNotMatch(betaPublish,/actions\/checkout|gradlew|npm install|NEXUS_/);
assert.match(betaPublish,/BETA_KEYSTORE_B64/);
assert.match(betaPublish,/EXPECTED_BETA_SIGNER/);
assert.match(betaPublish,/test "\$signer" = "\$EXPECTED_BETA_SIGNER"/);
assert.match(betaPublish,/sha256sum CINEMA-PRO-BETA-ARM64\.apk/);
assert.match(betaPublish,/gh release create "\$TAG" --repo "\$GITHUB_REPOSITORY"/);
assert.doesNotMatch(beta,/NEXUS_KEYSTORE|pull_request_target|--clobber/);
for(const line of beta.split('\n').filter(l=>l.trim().startsWith('uses:')||l.trim().startsWith('- uses:')))assert(/@[a-f0-9]{40}(?:\s|$)/.test(line),'unpinned private beta action '+line);
assert.match(setup,/'--private','--add-readme'/);
assert.match(setup,/Refusing to set up beta distribution in a non-private repository/);
assert.match(setup,/Existing beta signer mismatch/);
assert.match(setup,/RedirectStandardInput=\$true/);
assert.match(setup,/StandardInput\.Write\(\$Value\)/);
console.log('PASS private beta template guards; public CI and official signing remain separate');
