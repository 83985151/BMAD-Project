#requires -Version 7.5
param([Parameter(Mandatory)][string]$MySqlHome,[string]$MavenRepository,[switch]$Offline)
$ErrorActionPreference='Stop'
. (Join-Path (Split-Path $PSScriptRoot -Parent) 'scripts/Local-Dev.Common.ps1')
$repoRoot=(Get-LocalDevPaths).Repo
$proof=Join-Path $repoRoot ('.local/story27-cancellation-eligibility/'+[guid]::NewGuid().ToString('N').Substring(0,12))
[void](New-Item -ItemType Directory -Path $proof)
$prior=@{}
foreach($key in @('DB_URL','DB_USERNAME','DB_PASSWORD','MYSQL_PWD','EVENT_CREATION_MYSQL_TEST','CLUB_MANAGEMENT_TEST_URL','CLUB_MANAGEMENT_TEST_USER','CLUB_MANAGEMENT_TEST_PASSWORD','CLUB_MANAGEMENT_OBSERVER_USER','CLUB_MANAGEMENT_OBSERVER_PASSWORD','TEMP','TMP','MAVEN_OPTS')){$prior[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
$cancelMysql=$null;$rootSecret=$null;$appSecret=$null
$cancelOwned=@{mysqlId=$null;mysqlStart=$null}
$primaryFailure=$null
$checks=[Collections.Generic.List[object]]::new()
function Check([string]$Name,[bool]$Ok){$checks.Add([pscustomobject]@{name=$Name;passed=$Ok});if(-not $Ok){throw "Check failed: $Name"};Write-Host "PASS: $Name"}
function FreePort { $listener=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0);try{$listener.Start();return $listener.LocalEndpoint.Port}finally{$listener.Stop()} }
function SourceManifest([string]$Root=$repoRoot) {
 $files=@(Get-ChildItem -LiteralPath (Join-Path $Root 'backend/src/main') -Recurse -File)
 foreach($relative in @('backend/pom.xml','scripts/Local-Dev.Common.ps1','scripts/Test-StudentCancellationEligibility.ps1','backend/src/test/java/cn/edu/club/event/StudentCancellationEligibilityMySqlTest.java','tools/maven-central-settings.xml')){$files+=Get-Item -LiteralPath (Join-Path $Root $relative)}
 @($files|Sort-Object FullName|ForEach-Object{[pscustomobject]@{path=[IO.Path]::GetRelativePath($Root,$_.FullName).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash}})
}
Push-Location $repoRoot
try {
 try {
  $MySqlHome=(Resolve-Path -LiteralPath $MySqlHome).Path
  $baselineMain='0adbba4e67d4c22f2d1ac3de7a8d0bb5caf4c64f'
  $productionPaths=@('backend/src/main','backend/pom.xml','frontend/src','scripts/Local-Dev.Common.ps1','tools/maven-central-settings.xml')
  $candidate='backend/src/main/java/cn/edu/club/registration/application/StudentCancellationEligibilityService.java'
  & git diff --quiet $baselineMain -- @productionPaths ":(exclude)$candidate"
  $productionDiffExit=$LASTEXITCODE
  $untrackedProduction=@(& git ls-files --others -- @productionPaths|Where-Object {$_ -cne $candidate})
  Check 'other-production-inputs-match-fixed-baseline' ($productionDiffExit -eq 0 -and $LASTEXITCODE -eq 0 -and $untrackedProduction.Count -eq 0)
  $storyStatusAtExecution=[ordered]@{}
  $sprintText=[IO.File]::ReadAllText((Join-Path $repoRoot '_bmad-output/implementation-artifacts/sprint-status.yaml'))
  foreach($story in @('2-6','2-7')){
   $match=[regex]::Match($sprintText,'(?m)^  '+$story+'-[^:]+: ([a-z-]+)')
   if(-not $match.Success){throw '无法记录执行时故事状态'}
   $storyStatusAtExecution[$story]=$match.Groups[1].Value
  }
  $tempPath=Join-Path $proof 'java-tmp' ;[void](New-Item -ItemType Directory -Path $tempPath)
  $env:TEMP=$tempPath;$env:TMP=$tempPath
  $env:MAVEN_OPTS=($prior.MAVEN_OPTS+' -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8'+' -Djava.io.tmpdir="'+$tempPath+'" -Djdk.net.unixdomain.tmpdir="'+$tempPath+'"').Trim()
  $sourceFiles=SourceManifest;$sourceManifest=ConvertTo-Json -InputObject $sourceFiles -Compress
  # A fresh source/build directory prevents deleted classes/resources surviving in an old target.
  # This also works offline when maven-clean-plugin is not in the dependency cache.
  $buildRoot=Join-Path $proof 'build-source'
  if(Test-Path -LiteralPath $buildRoot){throw '拒绝复用构建目录'}
  foreach($entry in $sourceFiles){
   $destination=Join-Path $buildRoot $entry.path
   [void](New-Item -ItemType Directory -Path (Split-Path $destination -Parent) -Force)
   Copy-Item -LiteralPath (Join-Path $repoRoot $entry.path) -Destination $destination
  }
  Check 'fresh-build-source-manifest-exact' ((ConvertTo-Json -InputObject @(SourceManifest $buildRoot) -Compress) -ceq $sourceManifest)
  $settings=Join-Path $repoRoot 'tools/maven-central-settings.xml'
  $mavenArgs=@('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings,'-f',(Join-Path $buildRoot 'backend/pom.xml'),'-DskipTests')
  if($Offline){$mavenArgs+='-o'}
  if($MavenRepository){$mavenArgs+="-Dmaven.repo.local=$MavenRepository"}
  $mavenArgs+='package'
  & mvn.cmd @mavenArgs *> (Join-Path $proof 'build.log')
  if($LASTEXITCODE -ne 0){throw '当前源码打包失败；不使用旧JAR，见隔离build.log。'}
  Check 'source-manifest-stable-across-package' ((ConvertTo-Json -InputObject @(SourceManifest) -Compress) -ceq $sourceManifest)
  Check 'built-source-manifest-stable' ((ConvertTo-Json -InputObject @(SourceManifest $buildRoot) -Compress) -ceq $sourceManifest)
  $jar=Join-Path $buildRoot 'backend/target/club-event-api-0.1.0-SNAPSHOT.jar'
  $artifactHash=(Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash
  $sourceHash=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($sourceManifest)))
  $revision=(& git rev-parse HEAD).Trim();if($LASTEXITCODE -ne 0){throw '无法记录revision'}
  $version=Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqld.exe') -Arguments @('--no-defaults','--version')
  if($version.ExitCode -ne 0 -or $version.Out -notmatch '8[.]4[.]'){throw '需要MySQL8.4'}
  $dbPort=FreePort
  $data=Join-Path $proof 'data';$config=Join-Path $proof 'my.ini'
  if(Test-Path -LiteralPath $data){throw '拒绝复用数据库目录'}
  @"
[mysqld]
basedir="$($MySqlHome.Replace('\','/'))"
datadir="$($data.Replace('\','/'))"
port=$dbPort
bind-address=127.0.0.1
mysqlx=OFF
log-error="$((Join-Path $proof 'mysql.log').Replace('\','/'))"
"@|Set-Content -LiteralPath $config -Encoding utf8
  $runtime=[pscustomobject]@{Home=$MySqlHome;Port=$dbPort}
  $rootSecret=New-LocalPassword;$appSecret=New-LocalPassword;$env:MYSQL_PWD=$null
  $init=Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqld.exe') -Arguments @("--defaults-file=$config",'--initialize-insecure')
  if($init.ExitCode -ne 0){throw '隔离MySQL初始化失败'}
  $cancelMysql=Start-Process -FilePath (Join-Path $MySqlHome 'bin/mysqld.exe') -ArgumentList @("--defaults-file=`"$config`"") -WindowStyle Hidden -PassThru
  $cancelOwned.mysqlId=$cancelMysql.Id;$cancelOwned.mysqlStart=$cancelMysql.StartTime.Ticks
  for($i=0;$i -lt 150 -and -not (Test-LocalPort $dbPort);$i++){if($cancelMysql.HasExited){throw '隔离MySQL退出'};Start-Sleep -Milliseconds 200}
  $actual=Invoke-LocalSql $runtime 'root' '' 'SELECT @@datadir;'
  Check 'isolated-mysql-datadir-confirmed' ([IO.Path]::GetFullPath($actual).TrimEnd('\','/') -ceq [IO.Path]::GetFullPath($data).TrimEnd('\','/'))
  $mysqlVersion=Invoke-LocalSql $runtime 'root' '' 'SELECT VERSION();'
  Check 'real-mysql-version-8.4' ($mysqlVersion -match '^8[.]4[.]')
  [void](Invoke-LocalSql $runtime 'root' '' "ALTER USER 'root'@'localhost' IDENTIFIED BY '$rootSecret'; CREATE USER 'club_dev'@'127.0.0.1' IDENTIFIED BY '$appSecret';")
  $testSchema='b_club_management_'+(Split-Path $proof -Leaf)
  $observerSecret=New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' $rootSecret "CREATE DATABASE $testSchema; GRANT ALL ON $testSchema.* TO 'club_dev'@'127.0.0.1'; CREATE USER 'eligibility_observer'@'127.0.0.1' IDENTIFIED BY '$observerSecret'; GRANT SELECT ON performance_schema.* TO 'eligibility_observer'@'127.0.0.1'; GRANT PROCESS ON *.* TO 'eligibility_observer'@'127.0.0.1';")
  $env:EVENT_CREATION_MYSQL_TEST='true'
  $env:CLUB_MANAGEMENT_TEST_URL="jdbc:mysql://127.0.0.1:$dbPort/${testSchema}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true"
  $env:CLUB_MANAGEMENT_TEST_USER='club_dev';$env:CLUB_MANAGEMENT_TEST_PASSWORD=$appSecret
  $env:CLUB_MANAGEMENT_OBSERVER_USER='eligibility_observer';$env:CLUB_MANAGEMENT_OBSERVER_PASSWORD=$observerSecret
  $testArgs=@('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings,'-f',(Join-Path $buildRoot 'backend/pom.xml'),'-DskipTests=false','-Dmaven.test.skip=false','-Dtest=StudentCancellationEligibilityMySqlTest')
  if($Offline){$testArgs+='-o'};if($MavenRepository){$testArgs+="-Dmaven.repo.local=$MavenRepository"};$testArgs+='test'
  & mvn.cmd @testArgs *> (Join-Path $proof 'maven-test.log')
  if($LASTEXITCODE -ne 0){throw '本人取消资格MySQL专项失败，见本轮maven-test.log'}
  $reportPath=Join-Path $buildRoot 'backend/target/surefire-reports/TEST-cn.edu.club.event.StudentCancellationEligibilityMySqlTest.xml'
  [xml]$report=Get-Content -Raw -LiteralPath $reportPath
  Check 'eleven-real-mysql-tests-no-failure-error-or-skip' ($report.testsuite.name -ceq 'cn.edu.club.event.StudentCancellationEligibilityMySqlTest' -and [int]$report.testsuite.tests -eq 11 -and [int]$report.testsuite.failures -eq 0 -and [int]$report.testsuite.errors -eq 0 -and [int]$report.testsuite.skipped -eq 0)
  Copy-Item -LiteralPath $reportPath -Destination (Join-Path $proof 'test-report.xml')
  $log=[IO.File]::ReadAllText((Join-Path $proof 'maven-test.log'))
  $waits=@([regex]::Matches($log,'(?m)^STUDENT_CANCELLATION_ELIGIBILITY_LOCK_WAIT_EVIDENCE=(.+)$')|ForEach-Object{$_.Groups[1].Value.Trim()|ConvertFrom-Json})
  Check 'four-distinct-precise-activity-lock-waits' ($waits.Count -eq 4 -and @($waits.scenario|Sort-Object -Unique).Count -eq 4)
  foreach($scenario in @('cancel-before-eligibility','deadline-before-eligibility','current-before-eligibility','outer-transaction-retains-lock')){
   $r=@($waits|Where-Object scenario -ceq $scenario)
   Check $scenario ($r.Count -eq 1 -and $r[0].object_schema -ceq $testSchema -and $r[0].object_name -ceq 'club_event' -and $r[0].index_name -ceq 'PRIMARY' -and $r[0].lock_type -ceq 'RECORD' -and [string]$r[0].record_key -ceq [string]$r[0].expected_key -and [string]$r[0].blocking_record_key -ceq [string]$r[0].expected_key -and $r[0].waiting_status -ceq 'WAITING' -and $r[0].blocking_status -ceq 'GRANTED' -and $r[0].waiting_connection -ne $r[0].blocking_connection -and $r[0].confirmed_before_owner_commit -and $r[0].waiter_incomplete_when_observed -and $r[0].mismatched_connection_and_key_rejected)
  }
  $waits|ConvertTo-Json -Depth 10|Set-Content -Encoding utf8 (Join-Path $proof 'lock-waits.json')
  $results=@([regex]::Matches($log,'(?m)^ELIGIBILITY_RESULT_EVIDENCE=(.+)$')|ForEach-Object{$_.Groups[1].Value.Trim()|ConvertFrom-Json})
  Check 'parsed-result-evidence-complete-and-all-zero-writes' ($results.Count -ge 29 -and @($results|Where-Object {$_.sevenTablesUnchanged -ne $true}).Count -eq 0)
  foreach($reason in @('ELIGIBLE','EVENT_NOT_PUBLISHED','DEADLINE_REACHED','NO_CANCELLABLE_REGISTRATION')){Check ('result-reason-'+$reason) ($reason -cin $results.reason)}
  foreach($state in @('EFFECTIVE','PROMOTED','WAITLISTED')){Check ('closed-eligible-'+$state) (@($results|Where-Object {$_.ownState -ceq $state -and $_.registrationClosed -eq $true -and $_.eligible -eq $true}).Count -ge 1)}
  foreach($scenario in @('cancel-before-eligibility','deadline-before-eligibility','current-before-eligibility','outer-transaction-retains-lock')){
   $result=@($results|Where-Object scenario -ceq $scenario);$wait=@($waits|Where-Object scenario -ceq $scenario)
   Check ('wait-result-bound-'+$scenario) ($result.Count -eq 1 -and $wait.Count -eq 1 -and [string]$result[0].eventId -ceq [string]$wait[0].expected_key)
  }
  $results|ConvertTo-Json -Depth 15|Set-Content -Encoding utf8 (Join-Path $proof 'eligibility-results.json')
  $snapshots=@([regex]::Matches($log,'(?m)^ELIGIBILITY_CLOSURE_SNAPSHOT=(.+)$')|ForEach-Object{$_.Groups[1].Value.Trim()|ConvertFrom-Json})
  Check 'three-real-closure-and-registration-gate-snapshots' ($snapshots.Count -eq 3 -and @($snapshots.state|Sort-Object -Unique).Count -eq 3)
  $snapshots|ConvertTo-Json -Depth 25|Set-Content -Encoding utf8 (Join-Path $proof 'closure-snapshots.json')
  Check 'original-and-built-source-stable-through-eligibility-tests' (((ConvertTo-Json -InputObject @(SourceManifest) -Compress) -ceq $sourceManifest) -and ((ConvertTo-Json -InputObject @(SourceManifest $buildRoot) -Compress) -ceq $sourceManifest))
 } catch {$primaryFailure=$_;throw} finally {
  $cleanupFailures=[Collections.Generic.List[object]]::new()
  try {
   if($cancelMysql){$cancelMysql.Refresh();if(-not $cancelMysql.HasExited){
    try{
     $stop=Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqladmin.exe') -Arguments @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$dbPort",'--user=root','shutdown') -Password $rootSecret
     if($stop.ExitCode -ne 0 -or -not $cancelMysql.WaitForExit(10000)){throw '隔离MySQL正常关闭失败'}
    }catch{if(-not $cancelMysql.HasExited){$cancelMysql.Kill();if(-not $cancelMysql.WaitForExit(10000)){throw '隔离MySQL未退出'}}}
   }}
   if($null -ne $cancelOwned.mysqlId){$live=Get-Process -Id $cancelOwned.mysqlId -ErrorAction SilentlyContinue;if($live -and $live.StartTime.Ticks -eq $cancelOwned.mysqlStart){throw '本轮MySQL PID清理后仍存活'}}
  }catch{$cleanupFailures.Add([pscustomobject]@{stage='mysql-stop-or-pid-residue';errorType=$_.Exception.GetType().FullName})}
  finally{
   try{Restore-ProcessEnvironmentSnapshot -Snapshot $prior}catch{$cleanupFailures.Add([pscustomobject]@{stage='environment-restore';errorType=$_.Exception.GetType().FullName})}
   finally{$rootSecret=$null;$appSecret=$null;$observerSecret=$null}
  }
  if($primaryFailure -or $cleanupFailures.Count){[pscustomobject]@{execution='FAIL';date=(Get-Date -Format o);checks=$checks;primaryErrorType=$(if($primaryFailure){$primaryFailure.Exception.GetType().FullName}else{$null});cleanupFailures=@($cleanupFailures);successSummaryPublished=$false}|ConvertTo-Json -Depth 8|Set-Content (Join-Path $proof 'failure.json') -Encoding utf8}
  if($cleanupFailures.Count){if($primaryFailure){Write-Warning '测试及清理均出现错误，保留原测试错误'}else{throw ('清理失败：'+$cleanupFailures[0].stage)}}
 }
 Check 'owned-mysql-pid-confirmed-exited' ($cleanupFailures.Count -eq 0)
 # Publish success only after cleanup and exact environment restoration completed.
 $residue=@(Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'mysqld.exe'"|Where-Object {$_.CommandLine -and $_.CommandLine.Contains($proof)})
 Check 'independent-owned-process-residue-zero' ($residue.Count -eq 0)
 $evidenceFiles=@('maven-test.log','test-report.xml','lock-waits.json','eligibility-results.json','closure-snapshots.json','build.log')
 $evidenceHashes=@($evidenceFiles|ForEach-Object{[ordered]@{path=$_;sha256=(Get-FileHash -LiteralPath (Join-Path $proof $_) -Algorithm SHA256).Hash;bytes=(Get-Item -LiteralPath (Join-Path $proof $_)).Length}})
 [pscustomobject]@{date=(Get-Date -Format o);execution='PASS';review='PENDING_C';scope='Story2.7 AC2本人取消资格内部服务；真实MySQL/关闭/新增对照、身份隔离、边界与等待锁后重检；不含HTTP或取消写入';tests=11;failures=0;errors=0;skipped=0;checks=$checks;sourceSha256=$sourceHash;artifactSha256=$artifactHash;sourceFiles=$sourceFiles;revision=$revision;baseline=$baselineMain;mysqlVersion=$mysqlVersion;evidenceFiles=$evidenceHashes;processCleanupCompleted=$true;environmentRestored=$true;independentOwnedProcessResidue=0;existingProjectDatabaseTouched=$false;studentCancellationMutationImplemented=$false;httpImplemented=$false;wholeStoryStatusAtExecution=$storyStatusAtExecution}|ConvertTo-Json -Depth 10|Set-Content -Encoding utf8 (Join-Path $proof 'summary.json')
 Write-Host "本人取消资格11项MySQL专项通过；C正式评审待办；证据：$proof"
} catch {
 # 覆盖清理finally之后的最终CIM/残留检查异常；已有失败摘要不覆盖。
 if(-not (Test-Path -LiteralPath (Join-Path $proof 'failure.json'))){
  [pscustomobject]@{execution='FAIL';date=(Get-Date -Format o);checks=$checks;lastFailedCheck=@($checks|Where-Object {-not $_.passed}|Select-Object -ExpandProperty name);primaryErrorType=$_.Exception.GetType().FullName;cleanupFailures=@();failureStage='final-verification-or-publication';successSummaryPublished=(Test-Path -LiteralPath (Join-Path $proof 'summary.json'))}|ConvertTo-Json -Depth 8|Set-Content (Join-Path $proof 'failure.json') -Encoding utf8
 }
 throw
} finally {Pop-Location}
