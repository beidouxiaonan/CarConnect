param([string]$PythonPath='D:/Program Files/Python3.13.13/python.exe')
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath("$PSScriptRoot/..")
$work="$root/.private/apk-analysis/easyplay/spp-020"
$java="$root/.tooling/jdk25/bin/java.exe";$javac="$root/.tooling/jdk25/bin/javac.exe";$jar="$root/.tooling/jdk25/bin/jar.exe"
$bt="$root/.tooling/build-tools/android-15";$android="$root/.tooling/platform/android-4.2.2/android.jar";$jadx="$root/.tooling/jadx/lib/jadx-1.5.6-all.jar"
$env:PYTHONIOENCODING='utf-8'
function Run([string]$stage,[scriptblock]$block){
 $prev=$ErrorActionPreference;$ErrorActionPreference='Continue'
 try{$lines=& $block 2>&1;$code=$LASTEXITCODE}finally{$ErrorActionPreference=$prev}
 foreach($line in $lines){Write-Output "$line"}
 if($code -ne 0){throw "$stage failed: $code"}
}
Push-Location $root
try{
 foreach($path in @("$root/.private","$root/.private/apk-analysis","$root/.private/apk-analysis/easyplay",$work)){
  if((Test-Path -LiteralPath $path) -and ((Get-Item -LiteralPath $path).Attributes -band [IO.FileAttributes]::ReparsePoint)){throw 'Unexpected work link'}
 }
 Run 'Verify released SD8227 0.1.19 baseline' { & $PythonPath "$PSScriptRoot/patch.py" prepare }
 foreach($folder in @('build','original-primary','original-secondary','modified-primary','modified-secondary')){
  $target=[IO.Path]::GetFullPath("$work/$folder")
  if([IO.Path]::GetDirectoryName($target) -ne [IO.Path]::GetFullPath($work) -or -not $target.StartsWith($root+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)){throw 'Unsafe generated build path'}
  if(Test-Path -LiteralPath $target){
   if((Get-Item -LiteralPath $target).Attributes -band [IO.FileAttributes]::ReparsePoint){throw 'Unexpected output link'}
   Remove-Item -LiteralPath $target -Recurse -Force
  }
 }
 New-Item -ItemType Directory -Force "$work/build/stubs","$work/build/dependencies","$work/build/classes","$work/build/tests","$work/build/dex","$work/build/tools"|Out-Null
 $stubs=@(Get-ChildItem "$root/easyplay-integration17/stubs" -Recurse -Filter '*.java'|Where-Object Name -ne 'LegacySessionService.java'|ForEach-Object FullName)
 $stubs+="$work/LegacySessionService.java"
 Run 'Compile API17 dependency stubs' { & $javac --release 8 -encoding UTF-8 -cp $android -d "$work/build/stubs" @stubs }
 $deps=@(Get-ChildItem "$root/easyplay-integration17/src" -Recurse -Filter '*.java'|Where-Object Name -ne 'OemTransport.java'|ForEach-Object FullName)
 $deps+="$work/OemTransport.java"
 Run 'Compile old source only as dependency API, never package it' { & $javac --release 8 -encoding UTF-8 -cp "$work/build/stubs;$android" -d "$work/build/dependencies" @deps }
 $src=@(Get-ChildItem "$PSScriptRoot/src" -Recurse -Filter '*.java'|ForEach-Object FullName)
 Run 'Compile local recovery and shared operation API17' { & $javac --release 8 -encoding UTF-8 -cp "$work/build/dependencies;$work/build/stubs;$android" -d "$work/build/classes" @src }
 $tests=@(Get-ChildItem "$PSScriptRoot/test" -Filter '*.java'|ForEach-Object FullName)
 $cp="$work/build/classes;$work/build/dependencies;$work/build/stubs;$root/.tooling/test-libs/junit.jar;$root/.tooling/test-libs/hamcrest.jar;$android"
 Run 'Compile release/reconnect/cancellation/schema regression tests' { & $javac --release 8 -encoding UTF-8 -cp $cp -d "$work/build/tests" @tests }
 Run 'One-shot release, reoccupation, target identity, deadlines, journal and exact AIDL sample' { & $java "-Dvendor179=$root/.private/vendor-analysis/bc03-179/input.apk" -cp "$work/build/tests;$cp" org.junit.runner.JUnitCore com.shilapi.xcertplay.patch.RebuildSequenceTest com.shilapi.xcertplay.patch.RebuildSchemaTest com.shilapi.xcertplay.patch.SppReentryTest com.shilapi.xcertplay.patch.RestartPermitTest }
 $tests=@(Get-ChildItem "$root/easyplay-integration17/test" -Recurse -Filter '*.java'|ForEach-Object FullName)
 Run 'Compile recovery and exact firmware tests' { & $javac --release 8 -encoding UTF-8 -cp $cp -d "$work/build/tests" @tests }
 Run 'Socket exit, recovery, export and exact profile/schema regressions' { & $java -cp "$cp;$work/build/tests" org.junit.runner.JUnitCore com.shilapi.xcertplay.patch.DiagnosticsTest com.shilapi.xcertplay.patch.Bc03ProfilesTest com.shilapi.xcertplay.patch.StandbyReportTest com.shilapi.xcertplay.patch.StandbySppTest com.shilapi.xcertplay.patch.RecoveryExportTest com.shilapi.xcertplay.patch.SocketExitTest }
 New-Item -ItemType Directory -Force "$work/build/first-frame-fakes","$work/build/first-frame-tests"|Out-Null
 $fakes=@(Get-ChildItem "$root/easyplay-integration17/first-frame-test-stubs" -Recurse -Filter '*.java'|ForEach-Object FullName)
 Run 'Compile first-frame lifecycle and Service fakes' { & $javac --release 8 -encoding UTF-8 -cp "$work/build/classes;$work/build/dependencies;$work/build/stubs;$android" -d "$work/build/first-frame-fakes" @fakes }
 $framecp="$work/build/first-frame-fakes;$cp"
 $frameTests=@(Get-ChildItem "$root/easyplay-integration17/first-frame-test" -Recurse -Filter '*.java'|ForEach-Object FullName)
 Run 'Compile 30-second first-frame regressions' { & $javac --release 8 -encoding UTF-8 -cp $framecp -d "$work/build/first-frame-tests" @frameTests }
 Run '30-second boundary, rendered frame, cancellation and two-retry budget' { & $java -cp "$framecp;$work/build/first-frame-tests" org.junit.runner.JUnitCore com.shilapi.xcertplay.patch.FirstFramePolicyTest com.shilapi.xcertplay.patch.FirstFrameRecoveryTest }
 Run 'Production overlay only' { & $jar --create --file "$work/build/feature.jar" -C "$work/build/classes" . }
 Run 'Compile-only dependencies jar' { & $jar --create --file "$work/build/dependencies.jar" -C "$work/build/dependencies" . }
 Run 'Compile-only stubs jar' { & $jar --create --file "$work/build/stubs.jar" -C "$work/build/stubs" . }
 Run 'Rebuild DEX035 API17' { & $java -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --release --min-api 17 --lib $android --classpath "$work/build/dependencies.jar" --classpath "$work/build/stubs.jar" --output "$work/build/dex" "$work/build/feature.jar" }
 Copy-Item -LiteralPath "$work/build/dex/classes.dex" -Destination "$work/feature.dex"
 $secondary=@('EnhancementPanel','CarConnectInfo','AvDiagnostics','OemSppPause','OemTransport','AllLogsExport','OemTrace')|ForEach-Object {"Lcom/shilapi/xcertplay/patch/$_;"}
 $secondary+=@('Lcom/shilapi/xcertplay/legacy/LegacyConnectionScreen;','Lcom/shilapi/xcertplay/legacy/LegacySessionService;')
 $primary=@('StartupApplication','EntryActivity','StartupLog')|ForEach-Object {"Lio/github/beidouxiaonan/carconnect/startup/$_;"}
 Run 'Disassemble restricted secondary labels and transport lock integration' { & $java -cp $jadx "$PSScriptRoot/tools/DexTool.java" dis "$work/base-classes3.dex" "$work/original-secondary" @secondary }
 Run 'Disassemble startup version strings only' { & $java -cp $jadx "$PSScriptRoot/tools/DexTool.java" dis "$work/base-classes.dex" "$work/original-primary" @primary }
 Run 'Version labels and narrowly scoped SPP hooks' { & $PythonPath "$PSScriptRoot/patch.py" labels }
 Run 'Assemble secondary overlay' { & $java -cp $jadx "$PSScriptRoot/tools/DexTool.java" asm "$work/modified-secondary" "$work/labels.dex" }
 Run 'Assemble startup version overlay' { & $java -cp $jadx "$PSScriptRoot/tools/DexTool.java" asm "$work/modified-primary" "$work/primary.dex" }
 Run 'Preserve primary startup and provider' { & $java -Xmx1g -cp $jadx "$PSScriptRoot/tools/DexTool.java" merge "$work/patched-classes.dex" "$work/base-classes.dex" "$work/primary.dex" }
 Run 'Merge manual rebuild with retained functionality' { & $java -Xmx1g -cp $jadx "$PSScriptRoot/tools/DexTool.java" merge "$work/patched-classes3.dex" "$work/base-classes3.dex" "$work/labels.dex" "$work/feature.dex" }
 Run 'Compile independent canonical audit' { & $javac --release 8 -cp $jadx -d "$work/build/tools" "$PSScriptRoot/tools/StartupAudit.java" "$PSScriptRoot/tools/RebuildAudit.java" }
 Run 'Audit every previous class and transport method' { & $java -Xmx1g -cp "$jadx;$work/build/tools" RebuildAudit $work }
 Run 'Classic ZIP and version-only manifest update' { & $PythonPath "$PSScriptRoot/patch.py" repack }
 Run 'Independent manifest and payload regression checks' { & $PythonPath "$PSScriptRoot/test/test_manifest.py" }
 Run 'Align ZIP' { & "$bt/zipalign.exe" -f 4 "$work/unsigned.apk" "$work/aligned.apk" }
 $apk="$root/artifacts/CarConnect-0.1.20-SD8227-BC03-SPPRecovery-FirstFrame30s-AllLogs-Android4.2plus-ARMv7.apk"
 Run 'Pure V1 same-certificate signing' { & $java --enable-native-access=ALL-UNNAMED -jar "$bt/lib/apksigner.jar" sign --ks "$root/.private/kitkat-probe-debug.jks" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --min-sdk-version 17 --v1-signing-enabled true --v2-signing-enabled false --v3-signing-enabled false --v4-signing-enabled false --out $apk "$work/aligned.apk" }
 foreach($api in @(17,19,24)){Run "Verify V1 API$api" { & $java --enable-native-access=ALL-UNNAMED -jar "$bt/lib/apksigner.jar" verify --verbose --min-sdk-version $api --max-sdk-version $api $apk }}
 Run 'Certificate' { & $java --enable-native-access=ALL-UNNAMED -jar "$bt/lib/apksigner.jar" verify --print-certs $apk }
 Run 'Final alignment' { & "$bt/zipalign.exe" -c 4 $apk }
 Run 'Check API17 launcher and ABI metadata' { & "$bt/aapt2.exe" dump badging $apk | Select-String -Pattern 'package:|minSdkVersion:|targetSdkVersion:|launchable-activity:|native-code:' }
 Run 'Payload/ABI/DEX/manifest audit' { & $PythonPath "$PSScriptRoot/patch.py" audit }
 Write-Output "Output: $apk"
}finally{Pop-Location}
