#requires -Version 7.5
param([Parameter(Mandatory)][string]$MySqlHome,[string]$MavenRepository,[switch]$Offline,
 [string]$PlaywrightModule,[string]$EdgeExecutable='C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe')
$ErrorActionPreference='Stop'
. (Join-Path (Split-Path $PSScriptRoot -Parent) 'scripts/Local-Dev.Common.ps1')
$repoRoot=(Get-LocalDevPaths).Repo
$proof=Join-Path $repoRoot ('.local/story28-response-recovery/'+[guid]::NewGuid().ToString('N').Substring(0,12))
[void](New-Item -ItemType Directory -Path $proof)
$prior=@{}
foreach($key in @('DB_URL','DB_USERNAME','DB_PASSWORD','MYSQL_PWD','TEMP','TMP','MAVEN_OPTS')){$prior[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
$cancelMysql=$null;$cancelBackend=$null;$rootSecret=$null;$appSecret=$null
$cancelOwned=@{backendId=$null;backendStart=$null;mysqlId=$null;mysqlStart=$null}
$primaryFailure=$null
$checks=[Collections.Generic.List[object]]::new()
function Invoke-VerificationUtf8Native([string]$Executable,[string[]]$Arguments,[string]$InputText='',[string]$Password='') {
 $info=[Diagnostics.ProcessStartInfo]::new();$info.FileName=$Executable;$info.UseShellExecute=$false;$info.CreateNoWindow=$true
 $info.RedirectStandardInput=$true;$info.RedirectStandardOutput=$true;$info.RedirectStandardError=$true
 $info.StandardInputEncoding=[Text.UTF8Encoding]::new($false);$info.StandardOutputEncoding=[Text.UTF8Encoding]::new($false,$true);$info.StandardErrorEncoding=[Text.UTF8Encoding]::new($false,$true)
 foreach($argument in $Arguments){$info.ArgumentList.Add($argument)};if($Password){$info.Environment['MYSQL_PWD']=$Password}
 $process=[Diagnostics.Process]::new();$process.StartInfo=$info
 try {
  [void]$process.Start();$stdout=$process.StandardOutput.ReadToEndAsync();$stderr=$process.StandardError.ReadToEndAsync()
  if($InputText){$process.StandardInput.Write($InputText)};$process.StandardInput.Close()
  if(-not $process.WaitForExit(90000)){$process.Kill();throw 'UTF-8测试子进程超时'}
  [pscustomobject]@{ExitCode=$process.ExitCode;Out=$stdout.GetAwaiter().GetResult();Error=$stderr.GetAwaiter().GetResult()}
 } finally {$process.Dispose()}
}
function Check([string]$Name,[bool]$Ok){$checks.Add([pscustomobject]@{name=$Name;passed=$Ok});if(-not $Ok){throw "Check failed: $Name"};Write-Host "PASS: $Name"}
function FreePort { $listener=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0);try{$listener.Start();return $listener.LocalEndpoint.Port}finally{$listener.Stop()} }
function SourceManifest([string]$Root=$repoRoot) {
 $files=@(Get-ChildItem -LiteralPath (Join-Path $Root 'backend/src/main') -Recurse -File)+@(Get-ChildItem -LiteralPath (Join-Path $Root 'frontend/src') -Recurse -File)
 foreach($relative in @('backend/pom.xml','frontend/package.json','frontend/package-lock.json','frontend/vite.config.js','frontend/index.html','scripts/Local-Dev.Common.ps1','scripts/Initialize-DevAccounts.ps1','scripts/Test-EventCancellationBrowser.ps1','scripts/verification/event-cancellation-response-recovery.cjs','tools/maven-central-settings.xml')){$files+=Get-Item -LiteralPath (Join-Path $Root $relative)}
 @($files|Sort-Object FullName|ForEach-Object{[pscustomobject]@{path=[IO.Path]::GetRelativePath($Root,$_.FullName).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash}})
}
Push-Location $repoRoot
try {
 try {
  $tempPath=Join-Path $proof 'java-tmp';[void](New-Item -ItemType Directory -Path $tempPath)
  $env:TEMP=$tempPath;$env:TMP=$tempPath
  $env:MAVEN_OPTS=($prior.MAVEN_OPTS+' -Djava.io.tmpdir="'+$tempPath+'" -Djdk.net.unixdomain.tmpdir="'+$tempPath+'"').Trim()
  if(-not $PlaywrightModule){$PlaywrightModule=Join-Path $repoRoot '.local/ui-browser-tools/node_modules/playwright-core'}
  if(-not (Test-Path $PlaywrightModule) -or -not (Test-Path $EdgeExecutable)){throw '需要已安装的Playwright模块和Edge；不自动下载'}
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
  $credentialSet='story28-http-'+[guid]::NewGuid().ToString('N').Substring(0,24)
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
   $before=((Http '/api/auth/csrf' 'GET' $web).Content|ConvertFrom-Json -DateKind String).token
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
   $actor=@{web=$web;token=($fresh.Content|ConvertFrom-Json -DateKind String).token;oldToken=$before;oldCookieWeb=$oldCookieWeb;identity=($response.Content|ConvertFrom-Json -DateKind String)}
   # Later logins can also check the fixed full business baseline inside Login.
   if($null -ne (Get-Variable baseline -ErrorAction SilentlyContinue)){Rejected "$Username-old-cookie-replay-$($checks.Count)" (Http $detail 'GET' $oldCookieWeb) 401}
   return $actor
  }
  function RequestAs($Actor,[string]$Path,[string]$Method='GET',$Payload=$null,[hashtable]$Extra=@{}){
   $headers=@{'X-CSRF-TOKEN'=$Actor.token};foreach($key in $Extra.Keys){$headers[$key]=$Extra[$key]}
   $body='';if($null -ne $Payload){$body=$Payload|ConvertTo-Json -Compress}
   Http $Path $Method $Actor.web $headers $body
  }
  Check 'boot-applied-v1-through-v9-on-empty-schema' ((Invoke-LocalSql $runtime 'club_dev' $appSecret 'USE club_events; SELECT GROUP_CONCAT(version ORDER BY installed_rank) FROM flyway_schema_history WHERE success=1;') -ceq '1,2,3,4,5,6,7,8,9')
  Check 'cold-boot-created-no-users' ((Invoke-LocalSql $runtime 'club_dev' $appSecret 'USE club_events; SELECT COUNT(*) FROM app_user;') -ceq '0')
  Check 'cold-boot-log-confirms-nine-migrations' ((Get-Content (Join-Path $proof 'backend.log') -Raw) -match 'Successfully applied 9 migrations')
  # 直接初始化隔离JAR，不覆盖日常backend/target产物。
  $credentialFolder=Join-Path $repoRoot ".local/credentials/dev-accounts/$credentialSet"
  [void](New-Item -ItemType Directory -Path $credentialFolder)
  $setupKeys=@('DEV_ACCOUNT_SETUP','DEV_STUDENT_PASSWORD','DEV_MANAGER_PASSWORD','DEV_ADMIN_PASSWORD');$setupPrior=@{}
  foreach($key in $setupKeys){$setupPrior[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
  try {
   $env:DEV_ACCOUNT_SETUP='true'
   foreach($role in @('student','manager','admin')){
    $secret=New-LocalPassword;Save-LocalCredential (Join-Path $credentialFolder "$role.xml") "dev_$role" $secret
    [Environment]::SetEnvironmentVariable('DEV_'+$role.ToUpperInvariant()+'_PASSWORD',$secret,'Process');$secret=$null
   }
   $initialized=Invoke-PrivateNative -Executable $javaExecutable -Arguments @('-Dloader.main=cn.edu.club.account.InitializeDevelopmentAccounts','-cp',$jar,'org.springframework.boot.loader.launch.PropertiesLauncher')
   Check 'isolated-jar-account-initialization' ($initialized.ExitCode -eq 0)
  } finally {Restore-ProcessEnvironmentSnapshot -Snapshot $setupPrior;$initialized=$null}
  $admin=Login 'admin';$manager=Login 'manager';$student=Login 'student'
  $clubResponse=RequestAs $admin '/api/admin/clubs' 'POST' @{name='Story28 acceptance';description=''}
  Check 'admin-creates-club' ($clubResponse.StatusCode -eq 201)
  $clubId=($clubResponse.Content|ConvertFrom-Json -DateKind String).clubId;$managerId=$manager.identity.userId
  Check 'admin-assigns-manager' ((RequestAs $admin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$clubId}).StatusCode -eq 204)
  function CreatePublished([string]$label){
    $r=RequestAs $manager '/api/manager/events' 'POST' @{title=$label;content='Public content';location='Room';capacity=2;deadline='2090-01-02T00:00:00Z';startsAt='2090-01-03T00:00:00Z'}
    Check "create-$label" ($r.StatusCode -eq 201)
    $id=($r.Content|ConvertFrom-Json -DateKind String).eventId
    $r=RequestAs $admin "/api/admin/event-reviews/$id"
    $r=RequestAs $admin "/api/admin/event-reviews/$id/approve" 'POST' @{opinion='INTERNAL_REVIEW_SENTINEL'} @{'If-Match'=($r.Content|ConvertFrom-Json -DateKind String).reviewToken}
    Check "publish-$label" ($r.StatusCode -eq 200)
    return $id
  }
  function Sql([string]$query){
   $r=Invoke-VerificationUtf8Native -Executable (Join-Path $runtime.Home 'bin/mysql.exe') -Arguments @('--no-defaults','--default-character-set=utf8mb4','--protocol=TCP','--host=127.0.0.1',"--port=$($runtime.Port)",'--user=club_dev','--batch','--skip-column-names') -InputText "SET NAMES utf8mb4; USE club_events; $query" -Password $appSecret
   if($r.ExitCode -ne 0){throw '测试SQL失败，不输出认证诊断'};$r.Out.Trim()
  }
  function Rows([string]$query){$raw=Sql $query;ConvertFrom-Json -DateKind String -InputObject $raw -NoEnumerate}
  $tables=[ordered]@{club_event='event_id';event_review_history='review_id';event_cancellation_history='cancellation_id';registration_current='registration_id';registration_history='history_id';registration_request='user_id,event_id,action,request_id';registration_queue='event_id'}
  function BusinessSnapshot {
    $rows=[ordered]@{};foreach($table in $tables.Keys){$rows[$table]=Sql "SELECT * FROM $table ORDER BY $($tables[$table]);"};ConvertTo-Json -InputObject $rows -Compress
  }
  function CurrentRows([string]$id){Rows "SELECT COALESCE(JSON_ARRAYAGG(JSON_OBJECT('id',registration_id,'round',round_no,'version',version_no,'state',state,'wait',wait_seq,'registeredAt',registered_at)),JSON_ARRAY()) FROM registration_current WHERE event_id=$id;"}
  function CancelDetail([string]$id){$r=RequestAs $admin "/api/admin/event-cancellations/$id";Check "admin-read-$id" ($r.StatusCode -eq 200);$r.Content|ConvertFrom-Json -DateKind String}
  function CancelEvent([string]$id,[string]$reason){$d=CancelDetail $id;RequestAs $admin "/api/admin/event-cancellations/$id/cancel" 'POST' @{reason=$reason} @{'If-Match'=$d.cancellationToken}}
  $eventId=CreatePublished 'Story28 target unique'
  $controlId=CreatePublished 'Visible control'
  $sessionEventId=CreatePublished 'Late session target'
  # C-supplied PR44 seed convention, extended only as isolated fixture required by PR42 S01.
  # No production registration HTTP claimed; no daily database records are touched.
  $fixture=@"
INSERT INTO app_user(username,password_hash,role_code) SELECT CONCAT('s28_',n),password_hash,'STUDENT' FROM app_user JOIN (SELECT 1 n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 7) numbers WHERE username='dev_student';
INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq)
SELECT $eventId,user_id,IF(username='s28_3',3,1),IF(username='s28_3',7,1),CASE username WHEN 's28_1' THEN 'EFFECTIVE' WHEN 's28_2' THEN 'PROMOTED' WHEN 's28_3' THEN 'WAITLISTED' WHEN 's28_4' THEN 'CANCELLED' ELSE 'EVENT_INVALIDATED' END,'2030-01-01',CASE username WHEN 's28_2' THEN 8 WHEN 's28_3' THEN 9 ELSE NULL END FROM app_user WHERE username LIKE 's28_%';
INSERT INTO registration_queue(event_id,last_seq) VALUES($eventId,77);
INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST(CONCAT('r',registration_id) AS BINARY),'FIRST','ABSENT',registration_id,1,registered_at FROM registration_current WHERE event_id=$eventId;
INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST('round3' AS BINARY),'REAPPLY','CANCELLED',1,2,registration_id,3,registered_at FROM registration_current WHERE event_id=$eventId AND state='WAITLISTED';
INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,reason) SELECT registration_id,round_no,version_no,CASE state WHEN 'PROMOTED' THEN 'PROMOTE' WHEN 'CANCELLED' THEN 'STUDENT_CANCEL' ELSE 'EVENT_CANCEL' END,CASE state WHEN 'PROMOTED' THEN 'WAITLISTED' ELSE 'EFFECTIVE' END,state,registered_at,user_id,wait_seq,'original-fixture-history' FROM registration_current WHERE event_id=$eventId AND state IN ('PROMOTED','CANCELLED','EVENT_INVALIDATED');
"@
  $fixture|Set-Content -LiteralPath (Join-Path $proof 'c-fixture.sql') -Encoding utf8
  [void](Sql $fixture)
  $old=CurrentRows $eventId
  $oldHistory=Sql 'SELECT * FROM registration_history ORDER BY history_id;'
  $oldRequests=Sql 'SELECT user_id,event_id,action,HEX(request_id),intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request ORDER BY user_id,event_id,action,request_id;'
  $controlBefore=Sql "SELECT * FROM club_event WHERE event_id=$controlId;"
  $before=BusinessSnapshot;$before|Set-Content (Join-Path $proof 's01-before.json') -Encoding utf8
  $browserSecret=Get-PlainCredential ".local/credentials/dev-accounts/$credentialSet/admin.xml"
  try {
   $browserInput=@{repoRoot=$repoRoot;proof=$proof;playwrightModule=[IO.Path]::GetFullPath($PlaywrightModule);edge=$EdgeExecutable;base=$base;eventId=$eventId;sessionEventId=$sessionEventId;actorId=$admin.identity.userId;password=$browserSecret;reason='  网络响应丢失，场地不可用😀  '}|ConvertTo-Json -Compress
   $browserRun=Invoke-VerificationUtf8Native -Executable (Get-Command node.exe).Source -Arguments @((Join-Path $repoRoot 'scripts/verification/event-cancellation-response-recovery.cjs')) -InputText $browserInput
  } finally {$browserSecret=$null;$browserInput=$null}
  [IO.File]::WriteAllText((Join-Path $proof 'browser-run.txt'),$browserRun.Out+$browserRun.Error,[Text.UTF8Encoding]::new($false))
  Check 'U01-real-browser-finished' ($browserRun.ExitCode -eq 0)
  $browser=Get-Content (Join-Path $proof 'browser-result.json') -Raw -Encoding utf8|ConvertFrom-Json -DateKind String
  Check 'U01-browser-assertions-pass' ($browser.execution -ceq 'PASS' -and $browser.posts -eq 1 -and @($browser.checks|Where-Object {-not $_.passed}).Count -eq 0)
  $session=Get-Content (Join-Path $proof 'browser-session-result.json') -Raw -Encoding utf8|ConvertFrom-Json -DateKind String
  Check 'U02-browser-assertions-pass' ($session.execution -ceq 'PASS' -and $session.posts -eq 1 -and @($session.checks|Where-Object {-not $_.passed}).Count -eq 0)
  Check 'U02-empty-activity-committed-once' ((Sql "SELECT COUNT(*) FROM event_cancellation_history WHERE event_id=$sessionEventId;") -ceq '1' -and (Sql "SELECT lifecycle FROM club_event WHERE event_id=$sessionEventId;") -ceq 'CANCELLED')
  Check 'U02-no-registration-created' ((Sql "SELECT COUNT(*) FROM registration_current WHERE event_id=$sessionEventId;") -ceq '0')
  $cancelled=$browser.authoritativeResult
  Check 'U01-specified-unicode-reason-not-a-lossy-copy' ($cancelled.cancellation.publicReason -ceq '网络响应丢失，场地不可用😀')
  $current=CurrentRows $eventId
  $histories=Rows "SELECT COALESCE(JSON_ARRAYAGG(JSON_OBJECT('id',registration_id,'round',round_no,'version',version_after,'from',from_state,'to',to_state,'actor',operator_user_id,'time',DATE_FORMAT(occurred_at,'%Y-%m-%d %H:%i:%s.%f'),'wait',wait_seq,'reason',reason,'executor',executor_type,'source',trigger_source)),JSON_ARRAY()) FROM registration_history WHERE registration_id IN (SELECT registration_id FROM registration_current WHERE event_id=$eventId) AND action='EVENT_CANCEL' AND reason<>'original-fixture-history';"
  $histories|ConvertTo-Json -Depth 8|Set-Content (Join-Path $proof 's01-new-histories.json') -Encoding utf8
  Check 'S01-exactly-three-new-event-cancel-histories' ($histories.Count -eq 3)
  $utc=([datetimeoffset]::Parse($cancelled.cancellation.cancelledAt)).UtcDateTime.ToString('yyyy-MM-dd HH:mm:ss.ffffff')
  foreach($row in $old){
    $now=@($current|Where-Object id -eq $row.id)[0]
    Check "S01-$($row.id)-identity-round-sequence-and-registration-time-preserved" ($row.round -eq $now.round -and $row.wait -eq $now.wait -and $row.registeredAt -eq $now.registeredAt)
    if($row.state -in @('CANCELLED','EVENT_INVALIDATED')){
      Check "S01-$($row.id)-nonparticipating-current-untouched" (($row|ConvertTo-Json -Compress) -ceq ($now|ConvertTo-Json -Compress))
    }else{
      $h=@($histories|Where-Object id -eq $row.id)
      Check "S01-$($row.id)-state-and-version" ($now.state -ceq 'EVENT_INVALIDATED' -and $now.version -eq ($row.version+1))
      Check "S01-$($row.id)-one-correct-transition-history" ($h.Count -eq 1 -and $h[0].from -ceq $row.state -and $h[0].to -ceq 'EVENT_INVALIDATED' -and $h[0].round -eq $row.round -and $h[0].version -eq $now.version -and $h[0].wait -eq $row.wait)
      Check "S01-$($row.id)-history-actor-time-reason-and-null-structured-fields" ($h[0].actor.ToString() -ceq $admin.identity.userId -and $h[0].time -ceq $utc -and $h[0].reason -ceq $cancelled.cancellation.publicReason -and $null -eq $h[0].executor -and $null -eq $h[0].source)
    }
  }
  Check 'S01-original-history-unchanged' ((Sql "SELECT * FROM registration_history WHERE reason='original-fixture-history' ORDER BY history_id;") -ceq $oldHistory)
  Check 'S01-full-register-request-associations-unchanged' ((Sql 'SELECT user_id,event_id,action,HEX(request_id),intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request ORDER BY user_id,event_id,action,request_id;') -ceq $oldRequests)
  Check 'S01-queue-high-water-77-unchanged' ((Sql "SELECT last_seq FROM registration_queue WHERE event_id=$eventId;") -ceq '77')
  Check 'S01-no-active-or-waitlist-remains' ((Sql "SELECT COUNT(*) FROM registration_current WHERE event_id=$eventId AND state IN ('EFFECTIVE','PROMOTED','WAITLISTED');") -ceq '0')
  Check 'S01-one-activity-cancellation-audit' ((Sql "SELECT COUNT(*) FROM event_cancellation_history WHERE event_id=$eventId;") -ceq '1')
  Check 'S01-control-activity-unchanged' ((Sql "SELECT * FROM club_event WHERE event_id=$controlId;") -ceq $controlBefore)
  $after=BusinessSnapshot;$after|Set-Content (Join-Path $proof 's01-after.json') -Encoding utf8
  Check 'source-manifest-stable-through-browser-and-database' ((ConvertTo-Json -InputObject @(SourceManifest) -Compress) -ceq $sourceManifest)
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
    # 浏览器失败/超时也只回收含本轮独立profile的进程及其子树；PID重用时不操作。
    try {
     $all=@(Get-CimInstance Win32_Process)
     $owned=@($all|Where-Object {$_.Name -eq 'msedge.exe' -and $_.CommandLine -and $_.CommandLine.Contains((Join-Path $proof 'browser-profile'))})
     do {$ids=@($owned.ProcessId);$children=@($all|Where-Object {$_.ParentProcessId -in $ids -and $_.ProcessId -notin $ids});$owned+=$children}while($children.Count)
     foreach($item in @($owned|Sort-Object ProcessId -Descending)){
      $live=Get-CimInstance Win32_Process -Filter "ProcessId=$($item.ProcessId)" -ErrorAction SilentlyContinue
      if($live -and $live.CreationDate -eq $item.CreationDate){Stop-Process -Id $item.ProcessId -Force -ErrorAction Stop}
     }
     $left=@(Get-CimInstance Win32_Process|Where-Object {$_.CommandLine -and $_.CommandLine.Contains($proof)})
     if($left.Count){throw '本轮独立浏览器或服务进程仍残留'}
    } catch {$cleanupFailures.Add($_)}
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
 $residue=@(Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'mysqld.exe' OR Name = 'msedge.exe' OR Name = 'node.exe'"|Where-Object {$_.CommandLine -and $_.CommandLine.Contains($proof)})
 Check 'independent-owned-process-residue-zero' ($residue.Count -eq 0)
 [pscustomobject]@{date=(Get-Date -Format o);cases=@('U01','U02');execution='PASS';review='PENDING_C';scope='真实App/Edge与Session/CSRF，生产C适配器，U01响应丢失及U02同账号新会话隔离';checks=$checks;artifactSha256=$artifactHash;sourceSha256=$sourceHash;sourceFiles=$sourceFiles;revision=$revision;existingProjectDatabaseTouched=$false;accountFixture='C PR44 seed convention + PR42 S01 mixed isolated fixture; no registration HTTP claim';processCleanupCompleted=$true;environmentRestored=$true;independentOwnedProcessResidue=0;wholeStoryStatus='in-progress'}|ConvertTo-Json -Depth 7|Set-Content -LiteralPath (Join-Path $proof 'summary.json') -Encoding utf8
 Write-Host "U01/U02真实浏览器和数据库定向补证通过；正式C复核待办；证据：$proof"
} finally {Pop-Location}
