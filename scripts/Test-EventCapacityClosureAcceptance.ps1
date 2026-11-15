#requires -Version 7.5
param([Parameter(Mandatory)][string]$MySqlHome,[string]$MavenRepository,[switch]$Offline)
$ErrorActionPreference='Stop'
. (Join-Path (Split-Path $PSScriptRoot -Parent) 'scripts/Local-Dev.Common.ps1')
$repoRoot=(Get-LocalDevPaths).Repo
$proof=Join-Path $repoRoot ('.local/story26-27-closeout/'+[guid]::NewGuid().ToString('N').Substring(0,12))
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
 foreach($relative in @('backend/pom.xml','frontend/package.json','frontend/package-lock.json','frontend/vite.config.js','frontend/index.html','scripts/Local-Dev.Common.ps1','scripts/Initialize-DevAccounts.ps1','scripts/Test-EventCapacityClosureAcceptance.ps1','tools/maven-central-settings.xml')){$files+=Get-Item -LiteralPath (Join-Path $Root $relative)}
 @($files|Sort-Object FullName|ForEach-Object{[pscustomobject]@{path=[IO.Path]::GetRelativePath($Root,$_.FullName).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash}})
}
Push-Location $repoRoot
try {
 try {
  $MySqlHome=(Resolve-Path -LiteralPath $MySqlHome).Path
  $baselineMain='f71beeed881e59abfd43eed4a1422f8adb606a16'
  $productionPaths=@('backend/src/main','backend/pom.xml','frontend/src','frontend/package.json','frontend/package-lock.json','frontend/vite.config.js','frontend/index.html','scripts/Local-Dev.Common.ps1','scripts/Initialize-DevAccounts.ps1','tools/maven-central-settings.xml')
  & git diff --quiet $baselineMain -- @productionPaths
  $productionDiffExit=$LASTEXITCODE
  $untrackedProduction=@(& git ls-files --others -- @productionPaths)
  Check 'production-inputs-match-fixed-main' ($productionDiffExit -eq 0 -and $LASTEXITCODE -eq 0 -and $untrackedProduction.Count -eq 0)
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
  $credentialSet='story267-http-'+[guid]::NewGuid().ToString('N').Substring(0,24)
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
   $fresh=Http '/api/auth/csrf' 'GET' $web
   Check "$Username-post-login-csrf-$($checks.Count)" ($fresh.StatusCode -eq 200)
   $actor=@{web=$web;token=($fresh.Content|ConvertFrom-Json -DateKind String).token;oldToken=$before;identity=($response.Content|ConvertFrom-Json -DateKind String)}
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
  $clubResponse=RequestAs $admin '/api/admin/clubs' 'POST' @{name='容量关闭验收';description=''}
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
  function CurrentRows([string]$id){Rows "SELECT COALESCE(JSON_ARRAYAGG(JSON_OBJECT('id',registration_id,'event',event_id,'user',user_id,'round',round_no,'version',version_no,'state',state,'wait',wait_seq,'registeredAt',registered_at)),JSON_ARRAY()) FROM registration_current WHERE event_id=$id;"}
  $eventId=CreatePublished '容量与关闭主线贯通'
  $controlId=CreatePublished '公开对照活动'
  # 仅隔离夹具：非初始轮次、序号空洞、完整请求关联；不冒充真实学生取消。
  [void](Sql @"
INSERT INTO app_user(username,password_hash,role_code) SELECT CONCAT('s267_',n),password_hash,'STUDENT' FROM app_user JOIN (SELECT 1 n UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) numbers WHERE username='dev_student';
INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq)
SELECT $eventId,user_id,IF(username='s267_3',3,1),IF(username='s267_3',7,1),CASE username WHEN 's267_1' THEN 'EFFECTIVE' WHEN 's267_2' THEN 'PROMOTED' ELSE 'WAITLISTED' END,'2030-01-01',CASE username WHEN 's267_2' THEN 8 WHEN 's267_3' THEN 9 WHEN 's267_4' THEN 40 ELSE NULL END FROM app_user WHERE username IN ('s267_1','s267_2','s267_3','s267_4') ORDER BY CASE username WHEN 's267_4' THEN 1 WHEN 's267_3' THEN 2 ELSE 0 END,username;
INSERT INTO registration_queue(event_id,last_seq) VALUES($eventId,77);
INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST(CONCAT('r',registration_id) AS BINARY),'FIRST','ABSENT',registration_id,1,registered_at FROM registration_current WHERE event_id=$eventId;
INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at) SELECT user_id,event_id,'REGISTER',CAST('round3' AS BINARY),'REAPPLY','CANCELLED',2,6,registration_id,3,registered_at FROM registration_current WHERE event_id=$eventId AND round_no=3;
INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq,reason) SELECT registration_id,round_no,version_no,'REGISTER',NULL,state,registered_at,user_id,wait_seq,'isolated-existing-history' FROM registration_current WHERE event_id=$eventId;
"@)
  $participants=@{};$identities=[Collections.Generic.List[object]]::new()
  foreach($label in @('s267_1','s267_2','s267_3','s267_4','s267_5')){
   $participants[$label]=Login 'student' $label
   $identities.Add(@{label=$label;userId=$participants[$label].identity.userId;role=$participants[$label].identity.role})
  }
  foreach($entry in @(@{label='admin';actor=$admin},@{label='manager';actor=$manager})){ $identities.Add(@{label=$entry.label;userId=$entry.actor.identity.userId;role=$entry.actor.identity.role}) }
  $identities|ConvertTo-Json -Depth 5|Set-Content (Join-Path $proof 'identities.json') -Encoding utf8
  $httpProof=[Collections.Generic.List[object]]::new()
  function RecordHttp([string]$label,$response){
   $body=$response.Content|ConvertFrom-Json -AsHashtable -DateKind String
   foreach($key in @('editToken','reviewToken','closureToken','cancellationToken')){[void]$body.Remove($key);if($body.event){[void]$body.event.Remove($key)}}
   $httpProof.Add(@{label=$label;status=[int]$response.StatusCode;body=$body})
  }
  function SaveSnapshot([string]$label){$s=BusinessSnapshot;$s|Set-Content (Join-Path $proof "$label.json") -Encoding utf8;return $s}
  $capacityPath="/api/manager/events/$eventId/capacity";$closurePath="/api/manager/events/$eventId/registration-closure"
  $initial=SaveSnapshot 'before'
  $old=CurrentRows $eventId
  $controlBefore=Sql "SELECT * FROM club_event WHERE event_id=$controlId;"
  $early=@($old|Where-Object wait -eq 9)[0];$late=@($old|Where-Object wait -eq 40)[0]
  Check 'fixture-fifo-sequence-opposes-registration-id' ($early.id -gt $late.id)
  $oldRequests=Sql 'SELECT user_id,event_id,action,HEX(request_id),intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request ORDER BY user_id,event_id,action,request_id;'
  $oldHistory=Sql 'SELECT * FROM registration_history ORDER BY history_id;'
  $coreBefore=Sql "SELECT event_id,club_id,title,content,location,starts_at,deadline,created_at,lifecycle,public_cancellation_reason FROM club_event ORDER BY event_id;"
  $read=RequestAs $manager $capacityPath
  Check 'real-capacity-read-ready-with-effective-and-promoted-occupied' ($read.StatusCode -eq 200 -and ($read.Content|ConvertFrom-Json).registrationCapacityReady -and ($read.Content|ConvertFrom-Json).occupied -eq 2)
  RecordHttp 'capacity-before' $read
  $originalToken=($read.Content|ConvertFrom-Json).event.editToken
  $operationStart=Sql "SELECT DATE_FORMAT(UTC_TIMESTAMP(3),'%Y-%m-%d %H:%i:%s.%f');"
  $expanded=RequestAs $manager $capacityPath 'PATCH' @{capacity=3} @{'If-Match'=$originalToken}
  $operationEnd=Sql "SELECT DATE_FORMAT(UTC_TIMESTAMP(3),'%Y-%m-%d %H:%i:%s.%f');"
  RecordHttp 'open-expansion' $expanded
  $view=$expanded.Content|ConvertFrom-Json
  Check 'open-expansion-http-and-real-occupied' ($expanded.StatusCode -eq 200 -and $view.event.capacity -eq 3 -and $view.occupied -eq 3 -and $view.remaining -eq 0)
  $now=CurrentRows $eventId
  Check 'fifo-exact-current-row-set' ($now.Count -eq $old.Count -and ((@($now.id|Sort-Object)|ConvertTo-Json -Compress) -ceq (@($old.id|Sort-Object)|ConvertTo-Json -Compress)))
  foreach($row in $old){
   $current=@($now|Where-Object id -eq $row.id)[0]
   Check "fifo-$($row.id)-identity-round-sequence-time-preserved" ($current.event -eq $row.event -and $current.user -eq $row.user -and $current.round -eq $row.round -and $current.wait -eq $row.wait -and $current.registeredAt -ceq $row.registeredAt)
   if($row.state -ceq 'WAITLISTED' -and $row.wait -eq 9){Check 'fifo-earliest-round3-version7-promoted-exactly-once' ($current.state -ceq 'PROMOTED' -and $current.version -eq 8)}
   else{Check "fifo-$($row.id)-other-current-unchanged" (($current|ConvertTo-Json -Compress) -ceq ($row|ConvertTo-Json -Compress))}
  }
  $histories=Rows "SELECT COALESCE(JSON_ARRAYAGG(JSON_OBJECT('id',registration_id,'round',round_no,'version',version_after,'action',action,'from',from_state,'to',to_state,'actor',CAST(operator_user_id AS CHAR),'time',DATE_FORMAT(occurred_at,'%Y-%m-%d %H:%i:%s.%f'),'wait',wait_seq,'reason',reason,'executor',executor_type,'source',trigger_source)),JSON_ARRAY()) FROM registration_history WHERE reason IS NULL OR reason<>'isolated-existing-history';"
  $promoted=@($old|Where-Object { $_.state -ceq 'WAITLISTED' -and $_.wait -eq 9 })[0]
  Check 'fifo-one-complete-promote-history' ($histories.Count -eq 1 -and $histories[0].id -eq $promoted.id -and $histories[0].round -eq 3 -and $histories[0].version -eq 8 -and $histories[0].action -ceq 'PROMOTE' -and $histories[0].from -ceq 'WAITLISTED' -and $histories[0].to -ceq 'PROMOTED' -and $histories[0].wait -eq 9 -and $histories[0].actor -ceq $managerId -and $histories[0].executor -ceq 'SYSTEM' -and $histories[0].source -ceq 'CAPACITY_INCREASE' -and $null -ne $histories[0].time)
  Check 'promotion-time-in-server-utc-operation-interval-before-deadline' ($histories[0].time -cge $operationStart -and $histories[0].time -cle $operationEnd -and $histories[0].time -clt '2090-01-02 00:00:00.000000')
  @{operationStartUtc=$operationStart;operationEndUtc=$operationEnd;historyUtc=$histories[0].time;deadlineUtc='2090-01-02 00:00:00.000000'}|ConvertTo-Json|Set-Content (Join-Path $proof 'promotion-time.json') -Encoding utf8
  $histories|ConvertTo-Json -Depth 8|Set-Content (Join-Path $proof 'promotion-history.json') -Encoding utf8
  Check 'fifo-old-history-preserved' ((Sql "SELECT * FROM registration_history WHERE reason='isolated-existing-history' ORDER BY history_id;") -ceq $oldHistory)
  Check 'fifo-full-requests-unchanged' ((Sql 'SELECT user_id,event_id,action,HEX(request_id),intent_type,expected_state,expected_round,expected_version,registration_id,success_round,created_at FROM registration_request ORDER BY user_id,event_id,action,request_id;') -ceq $oldRequests)
  Check 'fifo-nonzero-queue77-preserved' ((Sql "SELECT last_seq FROM registration_queue WHERE event_id=$eventId;") -ceq '77')
  [void](SaveSnapshot 'after-expansion')
  function PublicDetail([string]$label,[int]$capacity,[int]$occupied,[string]$state){
   $beforeRead=BusinessSnapshot
   $r=RequestAs $student "/api/student/events/$eventId";$d=$r.Content|ConvertFrom-Json
   Check "$label-public-detail-capacity-state" ($r.StatusCode -eq 200 -and $d.capacity -eq $capacity -and $d.occupiedCount -eq $occupied -and $d.remainingCapacity -eq ($capacity-$occupied) -and $d.registrationStatus -ceq $state -and $d.eventStatus -ceq 'PUBLISHED')
   Check "$label-public-no-review-or-internal-data" ($r.Content -notmatch 'INTERNAL_REVIEW_SENTINEL|snapshot|editToken|reviewToken|password_hash')
   RecordHttp "$label-public-detail" $r
   Check "$label-detail-read-zero-writes" ((BusinessSnapshot) -ceq $beforeRead)
  }
  PublicDetail 'expanded' 3 3 'FULL'
  function RejectUnchanged([string]$label,$r,[int]$status,[string]$before){
   RecordHttp $label $r
   Check "$label-http-status" ($r.StatusCode -eq $status)
   Check "$label-seven-table-zero-writes" ((BusinessSnapshot) -ceq $before)
  }
  $stable=BusinessSnapshot
  RejectUnchanged 'same-capacity-noop' (RequestAs $manager $capacityPath 'PATCH' @{capacity=3} @{'If-Match'=$view.event.editToken}) 200 $stable
  RejectUnchanged 'below-occupied-refused' (RequestAs $manager $capacityPath 'PATCH' @{capacity=2} @{'If-Match'=$view.event.editToken}) 400 $stable
  RejectUnchanged 'core-field-smuggling-refused' (RequestAs $manager $capacityPath 'PATCH' @{capacity=4;title='非法替换'} @{'If-Match'=$view.event.editToken}) 400 $stable
  RejectUnchanged 'capacity-stale-token' (RequestAs $manager $capacityPath 'PATCH' @{capacity=4} @{'If-Match'=$originalToken}) 409 $stable
  RejectUnchanged 'student-capacity-write' (RequestAs $student $capacityPath 'PATCH' @{capacity=4} @{'If-Match'=$view.event.editToken}) 403 $stable
  RejectUnchanged 'capacity-missing-csrf' (Http $capacityPath 'PATCH' $manager.web @{'If-Match'=$view.event.editToken} '{"capacity":4}') 403 $stable
  $closure=RequestAs $manager $closurePath
  Check 'closure-before-eligible' ($closure.StatusCode -eq 200 -and ($closure.Content|ConvertFrom-Json).eligible)
  $closeToken=($closure.Content|ConvertFrom-Json).closureToken
  RejectUnchanged 'closure-student-write' (RequestAs $student $closurePath 'POST' @{} @{'If-Match'=$closeToken}) 403 $stable
  RejectUnchanged 'closure-missing-csrf' (Http $closurePath 'POST' $manager.web @{'If-Match'=$closeToken} '{}') 403 $stable
  RejectUnchanged 'closure-forged-reopen-field' (RequestAs $manager $closurePath 'POST' @{registrationClosed=$false} @{'If-Match'=$closeToken}) 400 $stable
  $closed=RequestAs $manager $closurePath 'POST' @{} @{'If-Match'=$closeToken}
  RecordHttp 'close-success' $closed
  Check 'closure-http-flag-and-lifecycle' ($closed.StatusCode -eq 200 -and ($closed.Content|ConvertFrom-Json).event.registrationClosed -and ($closed.Content|ConvertFrom-Json).event.lifecycle -ceq 'PUBLISHED')
  $closedSnapshot=SaveSnapshot 'after-closure'
  $expandedSnapshot=Get-Content -Raw (Join-Path $proof 'after-expansion.json')|ConvertFrom-Json -AsHashtable
  $closedTables=$closedSnapshot|ConvertFrom-Json -AsHashtable
  foreach($table in $tables.Keys|Where-Object {$_ -ne 'club_event'}){Check "closure-$table-unchanged" ($expandedSnapshot[$table] -ceq $closedTables[$table])}
  PublicDetail 'closed' 3 3 'MANUALLY_CLOSED'
  $publicList=RequestAs $student '/api/student/events?keyword=%E5%AE%B9%E9%87%8F'
  RecordHttp 'closed-public-search' $publicList
  Check 'closed-event-still-publicly-searchable' ($publicList.StatusCode -eq 200 -and $eventId -cin @(($publicList.Content|ConvertFrom-Json).items|ForEach-Object eventId))
  $registrationPath="/api/events/$eventId/registrations"
  $first=RequestAs $participants.s267_5 $registrationPath 'POST' @{requestId='closed-first';expectedState='ABSENT'}
  RecordHttp 'closed-first-refusal' $first
  Check 'closed-first-refused-with-registration-closed-reason' ($first.StatusCode -eq 409 -and $first.Content -match 'REGISTRATION_CLOSED')
  Check 'closed-first-refusal-zero-writes' ((BusinessSnapshot) -ceq $closedSnapshot)
  $waiterId=(Sql "SELECT registration_id FROM registration_current WHERE event_id=$eventId AND user_id=$($participants.s267_4.identity.userId);")
  $repeat=RequestAs $participants.s267_4 $registrationPath 'POST' @{requestId="r$waiterId";expectedState='ABSENT'}
  RecordHttp 'closed-legal-current-round-retry' $repeat
  Check 'closed-current-round-retry-returns-existing-waiter' ($repeat.StatusCode -eq 200 -and $repeat.Content -match 'WAITLISTED')
  Check 'closed-current-round-retry-zero-writes' ((BusinessSnapshot) -ceq $closedSnapshot)
  RejectUnchanged 'closed-repeat-with-original-token' (RequestAs $manager $closurePath 'POST' @{} @{'If-Match'=$closeToken}) 200 $closedSnapshot
  $closedCapacity=RequestAs $manager $capacityPath
  $expandedClosed=RequestAs $manager $capacityPath 'PATCH' @{capacity=5} @{'If-Match'=($closedCapacity.Content|ConvertFrom-Json).event.editToken}
  RecordHttp 'closed-expansion' $expandedClosed
  Check 'closed-expansion-keeps-closure-no-promotion' ($expandedClosed.StatusCode -eq 200 -and ($expandedClosed.Content|ConvertFrom-Json).event.capacity -eq 5 -and ($expandedClosed.Content|ConvertFrom-Json).event.registrationClosed -and ($expandedClosed.Content|ConvertFrom-Json).occupied -eq 3)
  $final=SaveSnapshot 'after-closed-expansion';$finalTables=$final|ConvertFrom-Json -AsHashtable
  foreach($table in $tables.Keys|Where-Object {$_ -ne 'club_event'}){Check "closed-expansion-$table-unchanged" ($finalTables[$table] -ceq $closedTables[$table])}
  PublicDetail 'closed-expanded' 5 3 'MANUALLY_CLOSED'
  $shrink=RequestAs $manager $capacityPath 'PATCH' @{capacity=3} @{'If-Match'=($expandedClosed.Content|ConvertFrom-Json).event.editToken}
  RecordHttp 'closed-valid-shrink-to-occupied' $shrink
  Check 'closed-shrink-to-occupied-succeeds' ($shrink.StatusCode -eq 200 -and ($shrink.Content|ConvertFrom-Json).event.capacity -eq 3 -and ($shrink.Content|ConvertFrom-Json).occupied -eq 3 -and ($shrink.Content|ConvertFrom-Json).event.registrationClosed)
  $final=SaveSnapshot 'final';$finalTables=$final|ConvertFrom-Json -AsHashtable
  foreach($table in $tables.Keys|Where-Object {$_ -ne 'club_event'}){Check "closed-shrink-$table-unchanged" ($finalTables[$table] -ceq $closedTables[$table])}
  Check 'all-operations-preserve-core-fields-and-control-event' ((Sql "SELECT event_id,club_id,title,content,location,starts_at,deadline,created_at,lifecycle,public_cancellation_reason FROM club_event ORDER BY event_id;") -ceq $coreBefore)
  Check 'full-control-event-row-preserved' ((Sql "SELECT * FROM club_event WHERE event_id=$controlId;") -ceq $controlBefore)
  $httpProof|ConvertTo-Json -Depth 15|Set-Content (Join-Path $proof 'http-results.json') -Encoding utf8
  Check 'source-manifest-stable-through-capacity-closure' ((ConvertTo-Json -InputObject @(SourceManifest) -Compress) -ceq $sourceManifest)
 } catch {$primaryFailure=$_;throw} finally {
  # Independent cleanup: backend failure must still attempt this run's MySQL cleanup.
  try {
   $cleanupFailures=[Collections.Generic.List[object]]::new()
   try {if($cancelBackend){$cancelBackend.Refresh();if(-not $cancelBackend.HasExited){$cancelBackend.Kill();if(-not $cancelBackend.WaitForExit(10000)){throw '测试后端未退出'}}}}
   catch {$cleanupFailures.Add([pscustomobject]@{stage='backend-stop';errorType=$_.Exception.GetType().FullName})}
   finally {
    try {if($cancelMysql){$cancelMysql.Refresh();if(-not $cancelMysql.HasExited){
     try{$stop=Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqladmin.exe') -Arguments @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$dbPort",'--user=root','shutdown') -Password $rootSecret;if($stop.ExitCode -ne 0){throw '隔离MySQL shutdown失败'};if(-not $cancelMysql.WaitForExit(10000)){throw '隔离MySQL shutdown超时'}}
     catch{if(-not $cancelMysql.HasExited){$cancelMysql.Kill();if(-not $cancelMysql.WaitForExit(10000)){throw '隔离MySQL未退出'}}}
    }}}
    catch {$cleanupFailures.Add([pscustomobject]@{stage='mysql-stop';errorType=$_.Exception.GetType().FullName})}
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
    } catch {$cleanupFailures.Add([pscustomobject]@{stage='owned-process-residue';errorType=$_.Exception.GetType().FullName})}
    # Independent PID/start-time lookup catches stale HasExited handles. Never kill a reused PID.
    foreach($kind in @('backend','mysql')){
     try {
      $ownedId=$cancelOwned[$kind+'Id'];$ownedStart=$cancelOwned[$kind+'Start']
      if($null -ne $ownedId){$live=Get-Process -Id $ownedId -ErrorAction SilentlyContinue;if($live -and $live.StartTime.Ticks -eq $ownedStart){throw "本次$kind PID清理后仍存活"}}
     } catch {$cleanupFailures.Add([pscustomobject]@{stage=('owned-pid-'+$kind);errorType=$_.Exception.GetType().FullName})}
    }
   }
  } finally {
   try {Restore-ProcessEnvironmentSnapshot -Snapshot $prior}
   catch {$cleanupFailures.Add([pscustomobject]@{stage='environment-restore';errorType=$_.Exception.GetType().FullName})}
   finally {$rootSecret=$null;$appSecret=$null}
  }
  if($primaryFailure -or $cleanupFailures.Count){
   [pscustomobject]@{execution='FAIL';date=(Get-Date -Format o);checks=$checks;lastFailedCheck=@($checks|Where-Object {-not $_.passed}|Select-Object -ExpandProperty name);primaryErrorType=$(if($primaryFailure){$primaryFailure.Exception.GetType().FullName}else{$null});cleanupFailures=@($cleanupFailures);successSummaryPublished=$false}|ConvertTo-Json -Depth 8|Set-Content (Join-Path $proof 'failure.json') -Encoding utf8
  }
  if($cleanupFailures.Count){
   # Keep the original test error; cleanup diagnostics contain no command line or credentials.
   if($primaryFailure){Write-Warning '测试失败且本轮进程清理或环境恢复失败；保留原测试错误。'}
   else {throw ('清理失败：'+$cleanupFailures[0].stage)}
  }
 }
 Check 'owned-jvm-and-mysql-pids-confirmed-exited' ($cleanupFailures.Count -eq 0)
 # Publish success only after cleanup and exact environment restoration completed.
 $residue=@(Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'mysqld.exe' OR Name = 'msedge.exe' OR Name = 'node.exe'"|Where-Object {$_.CommandLine -and $_.CommandLine.Contains($proof)})
 Check 'independent-owned-process-residue-zero' ($residue.Count -eq 0)
 $evidenceFiles=@('identities.json','promotion-history.json','promotion-time.json','http-results.json','before.json','after-expansion.json','after-closure.json','after-closed-expansion.json','final.json','build.log','backend.log')
 $evidenceHashes=@($evidenceFiles|ForEach-Object{[ordered]@{path=$_;sha256=(Get-FileHash -LiteralPath (Join-Path $proof $_) -Algorithm SHA256).Hash;bytes=(Get-Item -LiteralPath (Join-Path $proof $_)).Length}})
 [pscustomobject]@{date=(Get-Date -Format o);cases=@('capacity-closure-main-http');execution='PASS';review='PENDING_C';evidenceFiles=$evidenceHashes;scope='主线真实负责人容量PATCH、混合FIFO与完整历史、公开详情、手动关闭、首次报名拒绝及合法同轮重试；不含重报HTTP/学生主动取消';checks=$checks;artifactSha256=$artifactHash;sourceSha256=$sourceHash;sourceFiles=$sourceFiles;revision=$revision;baselineMain=$baselineMain;mysqlVersion=$mysqlVersion;productionInputsMatchFixedMain=$true;newAcceptanceBatchCount=1;existingProjectDatabaseTouched=$false;accountFixture='隔离MIXED及非初始轮次SQL夹具，不冒充真实学生取消';processCleanupCompleted=$true;environmentRestored=$true;independentOwnedProcessResidue=0;wholeStoryStatus=$storyStatusAtExecution;statusMeaning='执行时状态，不随之后正式评审改写';priorSuitesRerun=$false;studentCancellationVerified=$false;reapplyHttpVerified=$false}|ConvertTo-Json -Depth 7|Set-Content -LiteralPath (Join-Path $proof 'summary.json') -Encoding utf8
 Write-Host "容量与关闭主线贯通通过；C集中复核待办；证据：$proof"
} catch {
 # 覆盖清理finally之后的最终CIM/残留检查异常；已有失败摘要不覆盖。
 if(-not (Test-Path -LiteralPath (Join-Path $proof 'failure.json'))){
  [pscustomobject]@{execution='FAIL';date=(Get-Date -Format o);checks=$checks;lastFailedCheck=@($checks|Where-Object {-not $_.passed}|Select-Object -ExpandProperty name);primaryErrorType=$_.Exception.GetType().FullName;cleanupFailures=@();failureStage='final-verification-or-publication';successSummaryPublished=(Test-Path -LiteralPath (Join-Path $proof 'summary.json'))}|ConvertTo-Json -Depth 8|Set-Content (Join-Path $proof 'failure.json') -Encoding utf8
 }
 throw
} finally {Pop-Location}
