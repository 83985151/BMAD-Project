#requires -Version 7.5
param([Parameter(Mandatory)][string]$MySqlHome,[string]$MavenRepository,[switch]$Offline)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$repoRoot=(Get-LocalDevPaths).Repo
$proof=Join-Path $repoRoot ('.local/event-cancellation-http-tests/'+[guid]::NewGuid().ToString('N').Substring(0,12))
[void](New-Item -ItemType Directory -Path $proof)
$prior=@{}
foreach($key in @('DB_URL','DB_USERNAME','DB_PASSWORD','MYSQL_PWD','TEMP','TMP','MAVEN_OPTS')){$prior[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
$cancelMysql=$null;$cancelBackend=$null;$rootSecret=$null;$appSecret=$null
$cancelOwned=@{backendId=$null;backendStart=$null;mysqlId=$null;mysqlStart=$null}
$primaryFailure=$null
$checks=[Collections.Generic.List[object]]::new()
function Check([string]$Name,[bool]$Ok){$checks.Add([pscustomobject]@{name=$Name;passed=$Ok});if(-not $Ok){throw "Check failed: $Name"};Write-Host "PASS: $Name"}
function FreePort { $listener=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0);try{$listener.Start();return $listener.LocalEndpoint.Port}finally{$listener.Stop()} }
function SourceManifest([string]$Root=$repoRoot) {
 $files=@(Get-ChildItem -LiteralPath (Join-Path $Root 'backend/src/main') -Recurse -File)+@(Get-Item -LiteralPath (Join-Path $Root 'backend/pom.xml'))
 @($files|Sort-Object FullName|ForEach-Object{[pscustomobject]@{path=[IO.Path]::GetRelativePath($Root,$_.FullName).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash}})
}
Push-Location $repoRoot
try {
 try {
  $tempPath=Join-Path $proof 'java-tmp';[void](New-Item -ItemType Directory -Path $tempPath)
  $env:TEMP=$tempPath;$env:TMP=$tempPath
  $env:MAVEN_OPTS=($prior.MAVEN_OPTS+' -Djava.io.tmpdir="'+$tempPath+'" -Djdk.net.unixdomain.tmpdir="'+$tempPath+'"').Trim()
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
  $MySqlHome=(Resolve-Path -LiteralPath $MySqlHome).Path
  $version=Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqld.exe') -Arguments @('--no-defaults','--version')
  if($version.ExitCode -ne 0 -or $version.Out -notmatch '8[.]4[.]'){throw '需要MySQL8.4'}
  $dbPort=FreePort;do{$apiPort=FreePort}while($apiPort -eq $dbPort)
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
  [void](Invoke-LocalSql $runtime 'root' '' "ALTER USER 'root'@'localhost' IDENTIFIED BY '$rootSecret'; CREATE DATABASE club_events; CREATE USER 'club_dev'@'127.0.0.1' IDENTIFIED BY '$appSecret'; GRANT ALL ON club_events.* TO 'club_dev'@'127.0.0.1';")
  $env:DB_URL="jdbc:mysql://127.0.0.1:$dbPort/club_events?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true"
  $env:DB_USERNAME='club_dev';$env:DB_PASSWORD=$appSecret
  $credentialSet='cancel-http-'+[guid]::NewGuid().ToString('N').Substring(0,24)
  # The existing initializer's SkipBuild entry expects this canonical location. Supply only our new jar.
  $initializerJar=Join-Path $repoRoot 'backend/target/club-event-api-0.1.0-SNAPSHOT.jar'
  [void](New-Item -ItemType Directory -Path (Split-Path $initializerJar -Parent) -Force)
  Copy-Item -LiteralPath $jar -Destination $initializerJar -Force
  Check 'initializer-uses-fresh-build-jar' ((Get-FileHash -LiteralPath $initializerJar -Algorithm SHA256).Hash -ceq $artifactHash)
  & (Join-Path $PSScriptRoot 'Initialize-DevAccounts.ps1') -SkipBuild -GeneratePasswords -CredentialSet $credentialSet *> (Join-Path $proof 'initialize.log')
  # Sole SQL account fixture: same ADMIN hash, solely to disable/re-enable dev_admin via real HTTP.
  [void](Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; INSERT INTO app_user(username,password_hash,role_code,account_status) SELECT 'fixture_admin',password_hash,'ADMIN','ACTIVE' FROM app_user WHERE username='dev_admin';")
  # Oracle javapath/java.exe is a launcher here: its Process can exit while its JVM child lives.
  # Resolve java.home as the existing creation HTTP harness does, then own the actual JVM PID.
  $javaInfo=Invoke-PrivateNative -Executable (Get-Command java.exe).Source -Arguments @('-XshowSettings:properties','-version')
  $jdk=[regex]::Match($javaInfo.Out+$javaInfo.Error,'(?m)^\s*java[.]home\s*=\s*(.+?)\s*$').Groups[1].Value.Trim()
  if($javaInfo.ExitCode -ne 0 -or -not $jdk){throw '无法定位真实JDK'}
  $javaExecutable=Join-Path $jdk 'bin/java.exe'
  $cancelBackend=Start-Process -FilePath $javaExecutable -ArgumentList @("-Djava.io.tmpdir=`"$tempPath`"","-Djdk.net.unixdomain.tmpdir=`"$tempPath`"",'-jar',"`"$jar`"","--server.port=$apiPort") -WorkingDirectory $repoRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $proof 'backend.log') -RedirectStandardError (Join-Path $proof 'backend-error.log')
  $cancelOwned.backendId=$cancelBackend.Id;$cancelOwned.backendStart=$cancelBackend.StartTime.Ticks
  $base="http://127.0.0.1:$apiPort";$ready=$false
  for($i=0;$i -lt 120;$i++){try{if((Invoke-RestMethod "$base/api/system/health" -TimeoutSec 2).status -eq 'UP'){$ready=$true;break}}catch{};if($cancelBackend.HasExited){throw '后端退出'};Start-Sleep -Milliseconds 250}
  Check 'real-backend-database-health' $ready
  $cancelBackend.Refresh()
  Check 'owned-process-is-direct-jdk-jvm' (-not $cancelBackend.HasExited -and [IO.Path]::GetFullPath($cancelBackend.MainModule.FileName) -ieq [IO.Path]::GetFullPath($javaExecutable))
  function Http([string]$Path,[string]$Method='GET',[object]$Session=$null,[hashtable]$Headers=@{},[string]$Body=''){
   if($Session){[void]$Session.Headers.Remove('X-CSRF-TOKEN');[void]$Session.Headers.Remove('If-Match')}
   $request=@{Uri=$base+$Path;Method=$Method;SkipHttpErrorCheck=$true;TimeoutSec=10;Headers=$Headers}
   if($Session){$request.WebSession=$Session};if($Body){$request.Body=$Body;$request.ContentType='application/json'}
   Invoke-WebRequest @request
  }
  function Login([string]$Role,[string]$Username="dev_$Role"){
   $web=[Microsoft.PowerShell.Commands.WebRequestSession]::new()
   $before=((Http '/api/auth/csrf' 'GET' $web).Content|ConvertFrom-Json).token
   $anonymousCookie=$web.Cookies.GetCookies([uri]$base)['JSESSIONID']
   if(-not $anonymousCookie){throw '匿名CSRF未建立Session'}
   $oldCookieValue=$anonymousCookie.Value
   $secret=Get-PlainCredential ".local/credentials/dev-accounts/$credentialSet/$Role.xml"
   try{$response=Http '/api/auth/login' 'POST' $web @{'X-CSRF-TOKEN'=$before} (@{username=$Username;password=$secret}|ConvertTo-Json -Compress)}finally{$secret=$null}
   Check "$Username-login-$($checks.Count)" ($response.StatusCode -eq 200)
   $authenticatedCookie=$web.Cookies.GetCookies([uri]$base)['JSESSIONID']
   Check "$Username-login-rotates-session-cookie-$($checks.Count)" ($authenticatedCookie -and $authenticatedCookie.Value -cne $oldCookieValue)
   $oldCookieWeb=[Microsoft.PowerShell.Commands.WebRequestSession]::new()
   $oldCookieWeb.Cookies.Add([uri]$base,[Net.Cookie]::new('JSESSIONID',$oldCookieValue,'/'))
   $fresh=Http '/api/auth/csrf' 'GET' $web
   Check "$Username-post-login-csrf-$($checks.Count)" ($fresh.StatusCode -eq 200)
   $actor=@{web=$web;token=($fresh.Content|ConvertFrom-Json).token;oldToken=$before;oldCookieWeb=$oldCookieWeb;identity=($response.Content|ConvertFrom-Json)}
   # Later logins can also check the fixed full business baseline inside Login.
   if($null -ne (Get-Variable baseline -ErrorAction SilentlyContinue)){Rejected "$Username-old-cookie-replay-$($checks.Count)" (Http $detail 'GET' $oldCookieWeb) 401}
   return $actor
  }
  function RequestAs($Actor,[string]$Path,[string]$Method='GET',$Payload=$null,[hashtable]$Extra=@{}){
   $headers=@{'X-CSRF-TOKEN'=$Actor.token};foreach($key in $Extra.Keys){$headers[$key]=$Extra[$key]}
   $body='';if($null -ne $Payload){$body=$Payload|ConvertTo-Json -Compress}
   Http $Path $Method $Actor.web $headers $body
  }
  $admin=Login 'admin';$manager=Login 'manager';$student=Login 'student'
  Check 'migration-v1-through-v8' ((Invoke-LocalSql $runtime 'club_dev' $appSecret 'USE club_events; SELECT GROUP_CONCAT(version ORDER BY installed_rank) FROM flyway_schema_history WHERE success=1;') -ceq '1,2,3,4,5,6,7,8')
  $clubResponse=RequestAs $admin '/api/admin/clubs' 'POST' @{name='Cancellation HTTP';description=''}
  Check 'real-admin-creates-club' ($clubResponse.StatusCode -eq 201)
  $clubId=($clubResponse.Content|ConvertFrom-Json).clubId;$managerId=$manager.identity.userId
  Check 'real-admin-assigns-manager' ((RequestAs $admin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$clubId}).StatusCode -eq 204)
  $created=RequestAs $manager '/api/manager/events' 'POST' @{title='Cancellation HTTP';content='HTTP boundary';location='Room';capacity=3;deadline='2090-01-02T00:00:00Z';startsAt='2090-01-03T00:00:00Z'}
  Check 'real-manager-creates-pending-event' ($created.StatusCode -eq 201)
  $eventId=($created.Content|ConvertFrom-Json).eventId
  $review=RequestAs $admin "/api/admin/event-reviews/$eventId"
  Check 'real-admin-reads-review' ($review.StatusCode -eq 200)
  $approved=RequestAs $admin "/api/admin/event-reviews/$eventId/approve" 'POST' @{opinion=''} @{'If-Match'=($review.Content|ConvertFrom-Json).reviewToken}
  Check 'real-admin-publishes-event' ($approved.StatusCode -eq 200 -and ($approved.Content|ConvertFrom-Json).event.lifecycle -ceq 'PUBLISHED')
  $queue='/api/admin/event-cancellations';$detail="$queue/$eventId";$cancel="$detail/cancel"
  Check 'admin-queue-200' ((RequestAs $admin $queue).StatusCode -eq 200)
  $read=RequestAs $admin $detail
  Check 'admin-detail-200' ($read.StatusCode -eq 200)
  $match=($read.Content|ConvertFrom-Json).cancellationToken;$reason=@{reason='Public cancellation reason'};$json=$reason|ConvertTo-Json -Compress
  # Full rows, all columns, deterministic primary-key ordering; no account credentials are snapshotted.
  $tables=[ordered]@{club_event='event_id';event_review_history='review_id';event_cancellation_history='cancellation_id';registration_current='registration_id';registration_history='history_id';registration_request='user_id,event_id,action,request_id';registration_queue='event_id'}
  function BusinessSnapshot {
   $rows=[ordered]@{}
   foreach($table in $tables.Keys){$rows[$table]=Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; SELECT * FROM $table ORDER BY $($tables[$table]);"}
   ConvertTo-Json -InputObject $rows -Compress
  }
  $baseline=BusinessSnapshot
  $baseline|Set-Content -LiteralPath (Join-Path $proof 'business-baseline.json') -Encoding utf8
  function Rejected([string]$Name,$Response,[int]$Status,[string]$Code=''){
   Check "$Name-http-$Status" ($Response.StatusCode -eq $Status)
   if($Code){Check "$Name-code" (($Response.Content|ConvertFrom-Json).code -ceq $Code)}
   Check "$Name-full-business-snapshot-unchanged" ((BusinessSnapshot) -ceq $baseline)
  }
  foreach($initialActor in @($admin,$manager,$student)){Rejected "initial-login-old-cookie-replay-$($checks.Count)" (Http $detail 'GET' $initialActor.oldCookieWeb) 401}
  Rejected 'anonymous-queue' (Http $queue) 401
  Rejected 'anonymous-detail' (Http $detail) 401
  $anonymous=[Microsoft.PowerShell.Commands.WebRequestSession]::new()
  $anonymousToken=((Http '/api/auth/csrf' 'GET' $anonymous).Content|ConvertFrom-Json).token
  Rejected 'anonymous-own-csrf-cancel' (Http $cancel 'POST' $anonymous @{'X-CSRF-TOKEN'=$anonymousToken;'If-Match'=$match} $json) 401
  foreach($role in @('student','manager')){
   $actor=Get-Variable -Name $role -ValueOnly
   Rejected "$role-queue" (RequestAs $actor $queue) 403
   Rejected "$role-detail" (RequestAs $actor $detail) 403
   Rejected "$role-valid-csrf-cancel" (RequestAs $actor $cancel 'POST' $reason @{'If-Match'=$match}) 403
   Rejected "$role-forged-admin-identity" (RequestAs $actor $cancel 'POST' @{reason=$reason.reason;role='ADMIN';actorUserId=$admin.identity.userId;userId=$admin.identity.userId} @{'If-Match'=$match}) 403
  }
  Rejected 'admin-forged-identity-fields' (RequestAs $admin $cancel 'POST' @{reason=$reason.reason;role='ADMIN';actorUserId=$admin.identity.userId;userId=$admin.identity.userId} @{'If-Match'=$match}) 400
  Rejected 'admin-missing-csrf' (Http $cancel 'POST' $admin.web @{'If-Match'=$match} $json) 403
  Rejected 'admin-wrong-csrf' (Http $cancel 'POST' $admin.web @{'If-Match'=$match;'X-CSRF-TOKEN'='invalid'} $json) 403
  Rejected 'admin-pre-login-csrf' (Http $cancel 'POST' $admin.web @{'If-Match'=$match;'X-CSRF-TOKEN'=$admin.oldToken} $json) 403
  foreach($attempt in 1..2){Rejected "admin-dependency-not-ready-$attempt" (RequestAs $admin $cancel 'POST' $reason @{'If-Match'=$match}) 409 'EVENT_CANCELLATION_DEPENDENCY_NOT_READY'}
  $public=RequestAs $student "/api/student/events/$eventId"
  Check 'rejected-cancel-still-published-student-detail-200' ($public.StatusCode -eq 200 -and ($public.Content|ConvertFrom-Json).eventStatus -ceq 'PUBLISHED')
  # Three independently logged-in, previously usable sessions; do not consume the third until re-enabled.
  $oldGet=Login 'admin';$oldPost=Login 'admin';$untouched=Login 'admin'
  Rejected 'admin-cross-session-csrf' (Http $cancel 'POST' $admin.web @{'If-Match'=$match;'X-CSRF-TOKEN'=$oldGet.token} $json) 403
  foreach($session in @($oldGet,$oldPost,$untouched)){Check "old-admin-session-usable-$($checks.Count)" ((RequestAs $session $detail).StatusCode -eq 200)}
  $other=Login 'admin' 'fixture_admin';$adminId=$admin.identity.userId
  Check 'other-admin-disables-real-account' ((RequestAs $other "/api/admin/accounts/$adminId/status" 'PATCH' @{accountStatus='DISABLED'}).StatusCode -eq 200)
  Rejected 'disabled-old-independent-get' (RequestAs $oldGet $detail) 401 'AUTH_REQUIRED'
  Rejected 'disabled-old-independent-post' (RequestAs $oldPost $cancel 'POST' $reason @{'If-Match'=$match}) 401 'AUTH_REQUIRED'
  Check 'other-admin-re-enables-real-account' ((RequestAs $other "/api/admin/accounts/$adminId/status" 'PATCH' @{accountStatus='ACTIVE'}).StatusCode -eq 200)
  Rejected 're-enabled-untouched-old-session-still-expired' (RequestAs $untouched $detail) 401 'AUTH_REQUIRED'
  $fresh=Login 'admin'
  Check 're-login-new-session-get-200' ((RequestAs $fresh $detail).StatusCode -eq 200)
  Rejected 're-login-new-session-valid-csrf' (RequestAs $fresh $cancel 'POST' $reason @{'If-Match'=$match}) 409 'EVENT_CANCELLATION_DEPENDENCY_NOT_READY'
  Check 'logout-204' ((RequestAs $fresh '/api/auth/logout' 'POST').StatusCode -eq 204)
  Rejected 'logout-following-get' (RequestAs $fresh $detail) 401
  $loggedOut=Http $cancel 'POST' $fresh.web @{'X-CSRF-TOKEN'=$fresh.token;'If-Match'=$match} $json
  Check 'logout-old-csrf-post-explicitly-rejected' ($loggedOut.StatusCode -in @(401,403))
  Check 'logout-old-csrf-full-business-snapshot-unchanged' ((BusinessSnapshot) -ceq $baseline)
  Check 'source-manifest-stable-through-http' ((ConvertTo-Json -InputObject @(SourceManifest) -Compress) -ceq $sourceManifest)
 } catch {$primaryFailure=$_;throw} finally {
  # Independent cleanup: backend failure must still attempt this run's MySQL cleanup.
  try {
   $cleanupFailures=[Collections.Generic.List[object]]::new()
   try {if($cancelBackend){$cancelBackend.Refresh();if(-not $cancelBackend.HasExited){$cancelBackend.Kill();if(-not $cancelBackend.WaitForExit(10000)){throw '测试后端未退出'}}}}
   catch {$cleanupFailures.Add($_)}
   finally {
    try {if($cancelMysql){$cancelMysql.Refresh();if(-not $cancelMysql.HasExited){
     try{$stop=Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqladmin.exe') -Arguments @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$dbPort",'--user=root','shutdown') -Password $rootSecret;if($stop.ExitCode -ne 0){throw '隔离MySQL shutdown失败'};if(-not $cancelMysql.WaitForExit(10000)){throw '隔离MySQL shutdown超时'}}
     catch{if(-not $cancelMysql.HasExited){$cancelMysql.Kill();if(-not $cancelMysql.WaitForExit(10000)){throw '隔离MySQL未退出'}}}
    }}}
    catch {$cleanupFailures.Add($_)}
    # Independent PID/start-time lookup catches stale HasExited handles. Never kill a reused PID.
    foreach($kind in @('backend','mysql')){
     try {
      $ownedId=$cancelOwned[$kind+'Id'];$ownedStart=$cancelOwned[$kind+'Start']
      if($null -ne $ownedId){$live=Get-Process -Id $ownedId -ErrorAction SilentlyContinue;if($live -and $live.StartTime.Ticks -eq $ownedStart){throw "本次$kind PID清理后仍存活"}}
     } catch {$cleanupFailures.Add($_)}
    }
   }
  } finally {
   try {Restore-ProcessEnvironmentSnapshot -Snapshot $prior}
   catch {$cleanupFailures.Add($_)}
   finally {$rootSecret=$null;$appSecret=$null}
  }
  if($cleanupFailures.Count){
   # Keep the original test error; cleanup diagnostics contain no command line or credentials.
   if($primaryFailure){Write-Warning '测试失败且本轮进程清理或环境恢复失败；保留原测试错误。'}
   else {throw $cleanupFailures[0]}
  }
 }
 Check 'owned-jvm-and-mysql-pids-confirmed-exited' ($cleanupFailures.Count -eq 0)
 # Publish success only after cleanup and exact environment restoration completed.
 [pscustomobject]@{date=(Get-Date -Format o);scope='Story2.8 real Session/CSRF rejection boundaries only';mysqlVersion=$mysqlVersion;checks=$checks;artifactSha256=$artifactHash;sourceSha256=$sourceHash;sourceFiles=$sourceFiles;revision=$revision;existingProjectDatabaseTouched=$false;accountFixture='Only fixture_admin copied from dev_admin for real account status API; no registration fixtures or writes';successfulCancellationVerified=$false;productionCInvalidationVerified=$false;personalResultsVerified=$false;successfulCancellationPublicHidingHttpVerified=$false;concurrencyVerified=$false;p95Verified=$false;ownedProcessIds=$cancelOwned;javaExecutable=$javaExecutable;processCleanupCompleted=($cleanupFailures.Count -eq 0);environmentRestored=$true}|ConvertTo-Json -Depth 7|Set-Content -LiteralPath (Join-Path $proof 'http-summary.json') -Encoding utf8
 Write-Host "取消HTTP拒绝边界验证完成：$($checks.Count)项；证据：$proof"
} finally {Pop-Location}
