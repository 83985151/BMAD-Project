param([Parameter(Mandatory)][string]$MySqlHome)
$PendingEdit=$true
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$repoRoot=(Get-LocalDevPaths).Repo
Push-Location $repoRoot
try {
$reviewRoot=(Get-Location).Path
$proof=Join-Path $reviewRoot ('.local/event-review-http-tests/'+[guid]::NewGuid().ToString('N'))
[void](New-Item -ItemType Directory -Path $proof -Force)
function FreePort { $l=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0);try{$l.Start();return $l.LocalEndpoint.Port}finally{$l.Stop()} }
# Always build this working source tree; never trust a previously present JAR.
function SourceManifest {
 $files = @(Get-ChildItem -LiteralPath (Join-Path $repoRoot 'backend/src/main') -Recurse -File) + @(Get-Item -LiteralPath (Join-Path $repoRoot 'backend/pom.xml'))
 @($files | Sort-Object FullName | ForEach-Object { [pscustomobject]@{path=[IO.Path]::GetRelativePath($repoRoot,$_.FullName).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash} })
}
$sourceFiles = SourceManifest
$sourceManifest = $sourceFiles | ConvertTo-Json -Compress
$settings = Join-Path $repoRoot 'tools/maven-central-settings.xml'
& mvn.cmd -o --batch-mode --no-transfer-progress -gs $settings -s $settings -f (Join-Path $repoRoot 'backend/pom.xml') -DskipTests package *> (Join-Path $proof 'build.log')
if($LASTEXITCODE -ne 0){throw '当前源码打包失败；不会使用旧JAR，诊断保留在本次隔离日志。'}
if((SourceManifest | ConvertTo-Json -Compress) -ne $sourceManifest){throw '源码在打包期间改变，请重新运行验证。'}
$jar = Join-Path $repoRoot 'backend/target/club-event-api-0.1.0-SNAPSHOT.jar'
$artifactHash = (Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash
$sourceHash = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($sourceManifest)))
$gitDirArgument = '--git-dir=' + (Join-Path $repoRoot '.git')
$revision = (& git $gitDirArgument "--work-tree=$repoRoot" rev-parse HEAD).Trim()
if($LASTEXITCODE -ne 0){throw '无法记录验证修订版本。'}
$dbPort=FreePort;$apiPort=FreePort
$MySqlHome=(Resolve-Path -LiteralPath $MySqlHome).Path
$credentialSet='event-http-'+[guid]::NewGuid().ToString('N').Substring(0,24)
$mysqlVersion=Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqld.exe') -Arguments @('--no-defaults','--version')
if($mysqlVersion.ExitCode -ne 0 -or $mysqlVersion.Out -notmatch '8[.]4[.]'){throw '需要MySQL8.4程序目录'}
$data=Join-Path $proof 'data';$config=Join-Path $proof 'my.ini'
if(Test-Path -LiteralPath $data){throw 'Review database exists; refuse reuse without inspection'}
@"
[mysqld]
basedir="$($mysqlHome.Replace('\','/'))"
datadir="$($data.Replace('\','/'))"
port=$dbPort
bind-address=127.0.0.1
mysqlx=OFF
skip-log-bin
log-error="$((Join-Path $proof 'mysql.log').Replace('\','/'))"
"@ | Set-Content -LiteralPath $config -Encoding utf8
$runtime=[pscustomobject]@{Home=$mysqlHome;Port=$dbPort}
$mysql=$null;$backend=$null;$rootSecret=New-LocalPassword;$appSecret=New-LocalPassword
$prior=@{};foreach($key in @('DB_URL','DB_USERNAME','DB_PASSWORD','MYSQL_PWD')){$prior[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
$checks=[Collections.Generic.List[object]]::new()
function Check([string]$Name,[bool]$Ok){$checks.Add([pscustomobject]@{name=$Name;passed=$Ok});if(-not $Ok){throw "Check failed: $Name"};Write-Host "PASS: $Name"}
try{
 $env:MYSQL_PWD=$null
 $init=Invoke-PrivateNative -Executable (Join-Path $mysqlHome 'bin/mysqld.exe') -Arguments @("--defaults-file=$config",'--initialize-insecure')
 if($init.ExitCode -ne 0){throw 'Review MySQL initialization failed'}
 $mysql=Start-Process -FilePath (Join-Path $mysqlHome 'bin/mysqld.exe') -ArgumentList @("--defaults-file=`"$config`"") -WindowStyle Hidden -PassThru
 for($i=0;$i -lt 100 -and -not (Test-LocalPort $dbPort);$i++){Start-Sleep -Milliseconds 200}
 $actual=Invoke-LocalSql $runtime 'root' '' 'SELECT @@datadir;'
 if([IO.Path]::GetFullPath($actual).TrimEnd('\','/') -ne [IO.Path]::GetFullPath($data).TrimEnd('\','/')){throw 'Review datadir mismatch'}
 [void](Invoke-LocalSql $runtime 'root' '' "ALTER USER 'root'@'localhost' IDENTIFIED BY '$rootSecret'; CREATE DATABASE club_events; CREATE USER 'club_dev'@'127.0.0.1' IDENTIFIED BY '$appSecret'; GRANT ALL ON club_events.* TO 'club_dev'@'127.0.0.1';")
 $env:DB_URL="jdbc:mysql://127.0.0.1:$dbPort/club_events?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true";$env:DB_USERNAME='club_dev';$env:DB_PASSWORD=$appSecret
 ./scripts/Initialize-DevAccounts.ps1 -SkipBuild -GeneratePasswords -CredentialSet $credentialSet *> (Join-Path $proof 'initialize.log')
 [void](Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; UPDATE app_user SET user_id=9007199254740993 WHERE username='dev_student';")
 $javaInfo=Invoke-PrivateNative -Executable (Get-Command java.exe).Source -Arguments @('-XshowSettings:properties','-version')
 $jdk=[regex]::Match($javaInfo.Out+$javaInfo.Error,'(?m)^\s*java[.]home\s*=\s*(.+?)\s*$').Groups[1].Value.Trim()
 $jar=Join-Path $reviewRoot 'backend/target/club-event-api-0.1.0-SNAPSHOT.jar'
 $tempPath=Join-Path $proof 'java-tmp';[void](New-Item -ItemType Directory -Path $tempPath -Force)
 $backend=Start-Process -FilePath (Join-Path $jdk 'bin/java.exe') -ArgumentList @("-Djava.io.tmpdir=`"$tempPath`"","-Djdk.net.unixdomain.tmpdir=`"$tempPath`"",'-jar',"`"$jar`"","--server.port=$apiPort") -WorkingDirectory $reviewRoot -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $proof 'backend.log') -RedirectStandardError (Join-Path $proof 'backend-error.log')
 $base="http://127.0.0.1:$apiPort";$ready=$false
 for($i=0;$i -lt 90;$i++){try{if((Invoke-RestMethod "$base/api/system/health" -TimeoutSec 2).status -eq 'UP'){$ready=$true;break}}catch{};if($backend.HasExited){throw 'Review backend exited'};Start-Sleep -Milliseconds 250}
 Check 'real-database-backend-health' $ready
 function Http([string]$Path,[string]$Method='GET',[object]$Session=$null,[hashtable]$Headers=@{},[string]$Body=''){
  if($Session){[void]$Session.Headers.Remove('X-CSRF-TOKEN');[void]$Session.Headers.Remove('If-Match')}
  $args=@{Uri=$base+$Path;Method=$Method;SkipHttpErrorCheck=$true;TimeoutSec=10;Headers=$Headers};if($Session){$args.WebSession=$Session};if($Body){$args.Body=$Body;$args.ContentType='application/json'};Invoke-WebRequest @args
 }
 $sessions=@{}
 foreach($role in @('student','manager','admin')){
  $session=[Microsoft.PowerShell.Commands.WebRequestSession]::new()
  $token=((Http '/api/auth/csrf' 'GET' $session).Content|ConvertFrom-Json).token
  $secret=Get-PlainCredential ".local/credentials/dev-accounts/$credentialSet/$role.xml"
  $body=@{username="dev_$role";password=$secret}|ConvertTo-Json -Compress
  $response=Http '/api/auth/login' 'POST' $session @{'X-CSRF-TOKEN'=$token} $body
  Check "$role-real-database-login" ($response.StatusCode -eq 200)
  $token=((Http '/api/auth/csrf' 'GET' $session).Content|ConvertFrom-Json).token
  $sessions[$role]=@{web=$session;token=$token;identity=($response.Content|ConvertFrom-Json)}
  $body=$null;$secret=$null
 }
 $admin=$sessions['admin'];$manager=$sessions['manager'];$student=$sessions['student']
 function AsAdmin([string]$path,[string]$method='GET',[object]$payload=$null){
  $body='';if($null -ne $payload){$body=ConvertTo-Json -InputObject $payload -Compress}
  Http $path $method $admin.web @{'X-CSRF-TOKEN'=$admin.token} $body
 }
 function Count([string]$sql){[int](Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; $sql")}
 Check 'migration-v1-through-v6' ((Count 'SELECT COUNT(*) FROM flyway_schema_history WHERE success=1 AND version IN (1,2,3,4,5,6);') -eq 6)
 function AsManager([string]$path,[string]$method='GET',[object]$payload=$null){
  $body='';if($null -ne $payload){$body=ConvertTo-Json -InputObject $payload -Compress}
  Http $path $method $manager.web @{'X-CSRF-TOKEN'=$manager.token} $body
 }
 $payload=@{title='  创建活动  ';content='<script>纯文本</script>';location='  地点  ';capacity=3;deadline='2090-01-02T08:12:13.456987654+08:00';startsAt='2090-01-03T01:23:45.789123456-05:00'}
 Check 'anonymous-read-401' ((Http '/api/manager/events').StatusCode -eq 401)
 foreach($role in @('student','admin')){
  $actor=$sessions[$role]
  Check "$role-cannot-create" ((Http '/api/manager/events' 'POST' $actor.web @{'X-CSRF-TOKEN'=$actor.token} ($payload|ConvertTo-Json -Compress)).StatusCode -eq 403)
  Check "$role-cannot-read-list" ((Http '/api/manager/events' 'GET' $actor.web).StatusCode -eq 403)
 }
 Check 'unassigned-manager-hidden-404' ((AsManager '/api/manager/events' 'POST' $payload).StatusCode -eq 404)
 $first=AsAdmin '/api/admin/clubs' 'POST' @{name='Event Club A';description=''};$clubId=($first.Content|ConvertFrom-Json).clubId
 $second=AsAdmin '/api/admin/clubs' 'POST' @{name='Event Club B';description=''};$secondId=($second.Content|ConvertFrom-Json).clubId
 $managerId=$manager.identity.userId
 [void](AsAdmin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$clubId})
 $noCsrf=Http '/api/manager/events' 'POST' $manager.web @{} ($payload|ConvertTo-Json -Compress)
 Check 'csrf-required-no-write' ($noCsrf.StatusCode -eq 403 -and (Count 'SELECT COUNT(*) FROM club_event;') -eq 0)
 foreach($extra in @('clubId','userId','role','lifecycle','registrationClosed','publicCancellationReason')){
  $forged=$payload.Clone();$forged[$extra]='forged'
  Check "reject-forged-$extra" ((AsManager '/api/manager/events' 'POST' $forged).StatusCode -eq 400 -and (Count 'SELECT COUNT(*) FROM club_event;') -eq 0)
 }
 foreach($case in @(@{field='title';value=' '},@{field='title';value=('x'*101)},@{field='content';value=' '},@{field='content';value=('x'*5001)},@{field='location';value=('x'*201)},@{field='capacity';value=0},@{field='capacity';value=-1},@{field='capacity';value=1.5},@{field='capacity';value='2'},@{field='capacity';value=2147483648},@{field='deadline';value='invalid'},@{field='deadline';value='2030-01-01T00:00:00'},@{field='deadline';value=([DateTimeOffset]::UtcNow.AddDays(-1).ToString('o'))},@{field='deadline';value=$payload.startsAt})){
  $invalid=$payload.Clone();$invalid[$case.field]=$case.value
  $response=AsManager '/api/manager/events' 'POST' $invalid
  Check "invalid-$($case.field)-$($checks.Count)-no-write" ($response.StatusCode -eq 400 -and ($response.Content|ConvertFrom-Json).fieldErrors -and (Count 'SELECT COUNT(*) FROM club_event;') -eq 0)
 }
 $created=AsManager '/api/manager/events' 'POST' $payload;$event=$created.Content|ConvertFrom-Json;$eventId=$event.eventId
 Check 'created-pending-open-string-ids' ($created.StatusCode -eq 201 -and $eventId -is [string] -and $event.clubId -is [string] -and $event.clubId -eq $clubId -and $event.lifecycle -eq 'PENDING_REVIEW' -and -not $event.registrationClosed -and $null -eq $event.publicCancellationReason -and $event.title -eq '创建活动' -and $event.location -eq '地点')
 Check 'database-real-pending-fields' ((Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND club_id=$clubId AND title='创建活动' AND content='<script>纯文本</script>' AND lifecycle='PENDING_REVIEW' AND registration_closed=0 AND public_cancellation_reason IS NULL AND starts_at IS NOT NULL AND created_at IS NOT NULL;") -eq 1)
 $read=AsManager "/api/manager/events/$eventId";$readEvent=$read.Content|ConvertFrom-Json
 Check 'refresh-read-consistent' ($read.StatusCode -eq 200 -and $readEvent.eventId -eq $eventId -and $readEvent.content -eq $event.content -and $readEvent.deadline -eq $event.deadline -and $readEvent.createdAt -eq $event.createdAt)
 Check 'request-offset-fraction-exact-utc-response' (([DateTimeOffset]$event.deadline).UtcDateTime.ToString('yyyy-MM-ddTHH:mm:ss.fffZ') -eq '2090-01-02T00:12:13.456Z' -and ([DateTimeOffset]$event.startsAt).UtcDateTime.ToString('yyyy-MM-ddTHH:mm:ss.fffZ') -eq '2090-01-03T06:23:45.789Z')
 Check 'request-offset-fraction-exact-utc-database' ((Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND deadline='2090-01-02 00:12:13.456' AND starts_at='2090-01-03 06:23:45.789';") -eq 1)
 if($PendingEdit){
  function EditManager([string]$id,[object]$inputBody,[string]$token=''){
   $headers=@{'X-CSRF-TOKEN'=$manager.token};if($token){$headers['If-Match']=$token}
   Http "/api/manager/events/$id" 'PUT' $manager.web $headers ($inputBody|ConvertTo-Json -Compress)
  }
  $oldToken=$readEvent.editToken
  Check 'edit-detail-strong-fingerprint' ($oldToken -cmatch '^"[a-f0-9]{64}"$')
  $editBody=@{title='  更新活动  ';content='<b>纯文本修改</b>';location='  新的地点  ';capacity=5;deadline='2090-01-04T08:00:00.123987654+08:00';startsAt='2090-01-05T08:00:00.789987654+08:00'}
  $editJson=$editBody|ConvertTo-Json -Compress
  $anonymous=[Microsoft.PowerShell.Commands.WebRequestSession]::new()
  $anonymousToken=((Http '/api/auth/csrf' 'GET' $anonymous).Content|ConvertFrom-Json).token
  Check 'edit-anonymous-401' ((Http "/api/manager/events/$eventId" 'PUT' $anonymous @{'If-Match'=$oldToken;'X-CSRF-TOKEN'=$anonymousToken} $editJson).StatusCode -eq 401)
  foreach($role in @('student','admin')){
   $actor=$sessions[$role]
   Check "edit-$role-cannot-write" ((Http "/api/manager/events/$eventId" 'PUT' $actor.web @{'X-CSRF-TOKEN'=$actor.token;'If-Match'=$oldToken} $editJson).StatusCode -eq 403)
  }
  Check 'edit-missing-csrf-no-write' ((Http "/api/manager/events/$eventId" 'PUT' $manager.web @{'If-Match'=$oldToken} $editJson).StatusCode -eq 403 -and (Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND title='创建活动';") -eq 1)
  Check 'edit-missing-fingerprint-409' ((EditManager $eventId $editBody).StatusCode -eq 409)
  Check 'edit-wildcard-fingerprint-409' ((EditManager $eventId $editBody '*').StatusCode -eq 409)
  foreach($extra in @('clubId','userId','role','lifecycle','createdAt','registrationClosed')){
   $invalid=$editBody.Clone();$invalid[$extra]='forged'
   Check "edit-reject-forged-$extra" ((EditManager $eventId $invalid $oldToken).StatusCode -eq 400)
  }
  foreach($case in @(@{field='title';value=' '},@{field='content';value=('x'*5001)},@{field='capacity';value=0},@{field='deadline';value=([DateTimeOffset]::UtcNow.AddDays(-1).ToString('o'))},@{field='deadline';value=$editBody.startsAt})){
   $invalid=$editBody.Clone();$invalid[$case.field]=$case.value;$bad=EditManager $eventId $invalid $oldToken
   Check "edit-invalid-$($case.field)-$($checks.Count)-zero-write" ($bad.StatusCode -eq 400 -and ($bad.Content|ConvertFrom-Json).fieldErrors -and (Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND title='创建活动' AND capacity=3;") -eq 1)
  }
  $editedResponse=EditManager $eventId $editBody $oldToken;$edited=$editedResponse.Content|ConvertFrom-Json
  Check 'edit-success-preserves-id-club-created-state' ($editedResponse.StatusCode -eq 200 -and $edited.eventId -ceq $eventId -and $edited.clubId -ceq $clubId -and $edited.createdAt -eq $event.createdAt -and $edited.lifecycle -eq 'PENDING_REVIEW' -and -not $edited.registrationClosed -and $null -eq $edited.publicCancellationReason -and $edited.editToken -cne $oldToken)
  Check 'edit-six-fields-utc-millis-real-storage' ((Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND title='更新活动' AND content='<b>纯文本修改</b>' AND location='新的地点' AND capacity=5 AND deadline='2090-01-04 00:00:00.123' AND starts_at='2090-01-05 00:00:00.789';") -eq 1)
  $latest=(AsManager "/api/manager/events/$eventId").Content|ConvertFrom-Json
  Check 'edit-refreshed-snapshot-matches-response' ($latest.title -eq '更新活动' -and $latest.editToken -ceq $edited.editToken)
  Check 'edit-stale-fingerprint-rejects-preserves-new-data' ((EditManager $eventId $payload $oldToken).StatusCode -eq 409 -and (Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND title='更新活动' AND capacity=5;") -eq 1)
  # SQL fixtures exercise state gating; this is not an implemented Story2.3 review API.
  foreach($state in @('PUBLISHED','REJECTED','CANCELLED','UNKNOWN')){
   [void](Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; UPDATE club_event SET lifecycle='$state' WHERE event_id=$eventId;")
   Check "edit-$state-state-rejects-no-overwrite" ((EditManager $eventId $editBody $edited.editToken).StatusCode -eq 409 -and (Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND lifecycle='$state' AND title='更新活动';") -eq 1)
  }
  [void](Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; UPDATE club_event SET lifecycle='PENDING_REVIEW' WHERE event_id=$eventId;")
 }
 # Story2.3 production endpoints: no direct SQL transition is counted as review evidence.
 Check 'migration-v7-present' ((Count "SELECT COUNT(*) FROM flyway_schema_history WHERE success=1 AND version='7';") -eq 1)
 function Review([string]$action,[string]$snapshot,[string]$opinion=''){
  Http "/api/admin/event-reviews/$eventId/$action" 'POST' $admin.web @{'X-CSRF-TOKEN'=$admin.token;'If-Match'=$snapshot} (@{opinion=$opinion}|ConvertTo-Json -Compress)
 }
 $reviewDetailResponse=AsAdmin "/api/admin/event-reviews/$eventId"
 $reviewDetail=$reviewDetailResponse.Content|ConvertFrom-Json
 $reviewSnapshot=$reviewDetail.reviewToken
 Check 'review-strong-snapshot' ($reviewDetailResponse.StatusCode -eq 200 -and $reviewSnapshot -cmatch '^"[a-f0-9]{64}"$')
 Check 'review-queue-pending-only' (@((AsAdmin '/api/admin/event-reviews').Content|ConvertFrom-Json).Count -eq 1)
 foreach($role in @('student','manager')){
  $actor=$sessions[$role]
  Check "review-$role-forbidden" ((Http "/api/admin/event-reviews/$eventId/approve" 'POST' $actor.web @{'X-CSRF-TOKEN'=$actor.token;'If-Match'=$reviewSnapshot} '{}').StatusCode -eq 403)
 }
 Check 'review-anonymous-401' ((Http "/api/admin/event-reviews/$eventId").StatusCode -eq 401)
 Check 'review-csrf-required' ((Http "/api/admin/event-reviews/$eventId/approve" 'POST' $admin.web @{'If-Match'=$reviewSnapshot} '{}').StatusCode -eq 403)
 Check 'review-if-match-required' ((Review 'approve' '').StatusCode -eq 409)
 Check 'review-rejection-trim-required' ((Review 'reject' $reviewSnapshot '  ').StatusCode -eq 400)
 Check 'review-extra-identity-rejected' ((Http "/api/admin/event-reviews/$eventId/reject" 'POST' $admin.web @{'X-CSRF-TOKEN'=$admin.token;'If-Match'=$reviewSnapshot} '{"opinion":"x","actorUserId":"1"}').StatusCode -eq 400)
 [void](Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; CREATE TRIGGER review_http_fail BEFORE INSERT ON event_review_history FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='test rollback';")
 try { Check 'review-audit-error-http-500' ((Review 'approve' $reviewSnapshot).StatusCode -eq 500) }
 finally { [void](Invoke-LocalSql $runtime 'club_dev' $appSecret 'USE club_events; DROP TRIGGER review_http_fail;') }
 Check 'review-audit-error-atomic-rollback' ((Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND lifecycle='PENDING_REVIEW';") -eq 1 -and (Count 'SELECT COUNT(*) FROM event_review_history;') -eq 0)
 $reject=Review 'reject' $reviewSnapshot '  请修改  ';$rejected=$reject.Content|ConvertFrom-Json
 Check 'review-real-reject-and-history' ($reject.StatusCode -eq 200 -and $rejected.event.lifecycle -eq 'REJECTED' -and $rejected.history.Count -eq 1 -and $rejected.history[0].opinion -ceq '请修改' -and $rejected.history[0].actorUserId -eq $admin.identity.userId)
 $managerResultResponse=AsManager "/api/manager/events/$eventId/review-result";$managerResult=$managerResultResponse.Content|ConvertFrom-Json
 Check 'review-manager-authorized-opinion-no-audit' ($managerResultResponse.StatusCode -eq 200 -and $managerResult.latestOutcome.opinion -ceq '请修改' -and $null -eq $managerResult.history -and $null -eq $managerResult.latestOutcome.actorUserId)
 Check 'review-manager-no-admin-audit-entry' ((AsManager "/api/admin/event-reviews/$eventId").StatusCode -eq 403)
 $resubmitResponse=Http "/api/manager/events/$eventId/resubmit" 'POST' $manager.web @{'X-CSRF-TOKEN'=$manager.token;'If-Match'=$managerResult.reviewToken} ($editBody|ConvertTo-Json -Compress)
 $resubmitted=$resubmitResponse.Content|ConvertFrom-Json
 Check 'review-real-resubmit-retains-id-created-history' ($resubmitResponse.StatusCode -eq 200 -and $resubmitted.eventId -ceq $eventId -and $resubmitted.createdAt -eq $event.createdAt -and $resubmitted.lifecycle -eq 'PENDING_REVIEW' -and (Count 'SELECT COUNT(*) FROM event_review_history;') -eq 1)
 Check 'review-old-same-content-snapshot-rejected' ((Review 'approve' $reviewSnapshot).StatusCode -eq 409)
 $refreshed=(AsAdmin "/api/admin/event-reviews/$eventId").Content|ConvertFrom-Json
 $approve=Review 'approve' $refreshed.reviewToken;$approved=$approve.Content|ConvertFrom-Json
 Check 'review-real-approve-empty-opinion-atomic-history' ($approve.StatusCode -eq 200 -and $approved.event.lifecycle -eq 'PUBLISHED' -and $approved.history.Count -eq 2 -and $approved.history[1].opinion -ceq '')
 Check 'review-repeat-is-conflict-no-third-history' ((Review 'reject' $refreshed.reviewToken 'late').StatusCode -eq 409 -and (Count 'SELECT COUNT(*) FROM event_review_history;') -eq 2)
 Check 'review-queue-excludes-published' (@((AsAdmin '/api/admin/event-reviews').Content|ConvertFrom-Json).Count -eq 0)
 Check 'review-no-resubmit-published' ((Http "/api/manager/events/$eventId/resubmit" 'POST' $manager.web @{'X-CSRF-TOKEN'=$manager.token;'If-Match'=$approved.reviewToken} ($editBody|ConvertTo-Json -Compress)).StatusCode -eq 409)
 $maxima=$payload.Clone();$maxima.title='😀'*100;$maxima.location='😀'*200;$maxima.content='😀'*5000
 $maximumResponse=AsManager '/api/manager/events' 'POST' $maxima;$maximum=$maximumResponse.Content|ConvertFrom-Json
 $maximumRead=(AsManager "/api/manager/events/$($maximum.eventId)").Content|ConvertFrom-Json
 Check 'unicode-maxima-response-roundtrip' ($maximumResponse.StatusCode -eq 201 -and $maximumRead.title -eq $maxima.title -and $maximumRead.location -eq $maxima.location -and $maximumRead.content -eq $maxima.content)
 Check 'unicode-maxima-database-roundtrip' ((Count "SELECT COUNT(*) FROM club_event WHERE event_id=$($maximum.eventId) AND title=REPEAT(CONVERT(0xF09F9880 USING utf8mb4),100) AND location=REPEAT(CONVERT(0xF09F9880 USING utf8mb4),200) AND content=REPEAT(CONVERT(0xF09F9880 USING utf8mb4),5000);") -eq 1)

 # Discard a successful POST response deliberately; the current-club list must recover its ID without replay.
 $lost=$payload.Clone();$lost.title='response-discarded'
 [void](AsManager '/api/manager/events' 'POST' $lost)
 $list=AsManager '/api/manager/events';$rows=@($list.Content|ConvertFrom-Json)
 Check 'lost-response-recovered-via-list-no-replay' ($list.StatusCode -eq 200 -and $rows.Count -eq 3 -and @($rows|Where-Object title -eq 'response-discarded').Count -eq 1)
 [void](AsAdmin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$secondId})
 $hidden=AsManager "/api/manager/events/$eventId";$missing=AsManager '/api/manager/events/9223372036854775807'
 Check 'moved-manager-hidden-404-identical' ($hidden.StatusCode -eq 404 -and $missing.StatusCode -eq 404 -and $hidden.Content -eq $missing.Content)
 $rows=@((AsManager '/api/manager/events').Content|ConvertFrom-Json)
 if($PendingEdit){
  $foreignEdit=EditManager $eventId $editBody $edited.editToken;$missingEdit=EditManager '9223372036854775807' $editBody $edited.editToken
  Check 'edit-cross-club-hidden-like-missing-404' ($foreignEdit.StatusCode -eq 404 -and $missingEdit.StatusCode -eq 404 -and $foreignEdit.Content -ceq $missingEdit.Content)
 }
 Check 'new-club-list-excludes-old-events' ($rows.Count -eq 0)
 $moved=AsManager '/api/manager/events' 'POST' $payload;$newEvent=$moved.Content|ConvertFrom-Json
 Check 'next-create-latest-membership-history-unchanged' ($moved.StatusCode -eq 201 -and $newEvent.clubId -eq $secondId -and (Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND club_id=$clubId;") -eq 1)
 [void](AsAdmin "/api/admin/clubs/$secondId/disable" 'POST')
 Check 'disabled-club-reject-create' ((AsManager '/api/manager/events' 'POST' $payload).StatusCode -eq 409 -and (Count 'SELECT COUNT(*) FROM club_event;') -eq 4)
 Check 'disabled-club-keeps-read' ((AsManager "/api/manager/events/$($newEvent.eventId)").StatusCode -eq 200 -and @((AsManager '/api/manager/events').Content|ConvertFrom-Json).Count -eq 1)
 if($PendingEdit){
  Check 'edit-disabled-club-denied-409-read-preserved' ((EditManager $newEvent.eventId $editBody $newEvent.editToken).StatusCode -eq 409 -and (AsManager "/api/manager/events/$($newEvent.eventId)").StatusCode -eq 200)
  [void](AsAdmin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$null})
  Check 'edit-unassigned-manager-hidden-404' ((EditManager $newEvent.eventId $editBody $newEvent.editToken).StatusCode -eq 404)
 }
 if($PendingEdit){
  $disabledAccount=AsAdmin "/api/admin/accounts/$managerId/status" 'PATCH' @{accountStatus='DISABLED'}
  Check 'edit-account-disable-revokes-session' ($disabledAccount.StatusCode -eq 200)
  Check 'edit-revoked-session-old-csrf-no-write' ((Http "/api/manager/events/$eventId" 'PUT' $manager.web @{'X-CSRF-TOKEN'=$manager.token;'If-Match'=$oldToken} $editJson).StatusCode -eq 401 -and (Count "SELECT COUNT(*) FROM club_event WHERE event_id=$eventId AND title='更新活动';") -eq 1)
 } else { [void](Http '/api/auth/logout' 'POST' $manager.web @{'X-CSRF-TOKEN'=$manager.token}) }
 Check 'expired-session-read-401' ((Http '/api/manager/events' 'GET' $manager.web).StatusCode -eq 401)
 Check 'no-extra-write-after-session-expired' ((Count 'SELECT COUNT(*) FROM club_event;') -eq 4)
 [pscustomobject]@{date=(Get-Date -Format o);scope=$(if($PendingEdit){'Story2.3真实Session/CSRF审核、驳回重提、历史快照、审计回滚及Story2.1/2.2回归；旧状态门禁场景单独标识SQL夹具'}else{'Story2.1真实Session/CSRF创建、读取、列表、伪造拒绝与归属/停用检查'});pendingEditEnabled=[bool]$PendingEdit;checks=$checks;artifactSha256=$artifactHash;sourceSha256=$sourceHash;revision=$revision;sourceFiles=$sourceFiles;existingProjectDatabaseTouched=$false}|ConvertTo-Json -Depth 6|Set-Content (Join-Path $proof 'http-summary.json') -Encoding utf8
 Write-Host "活动创建HTTP验证完成：$($checks.Count)项；证据：$proof"
} finally{
 try {
 if($backend -and -not $backend.HasExited){$backend.Kill();[void]$backend.WaitForExit(10000)}
 if($mysql -and -not $mysql.HasExited){try{$stop=Invoke-PrivateNative -Executable (Join-Path $mysqlHome 'bin/mysqladmin.exe') -Arguments @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$dbPort",'--user=root','shutdown') -Password $rootSecret;if($stop.ExitCode -ne 0){throw 'shutdown failed'};[void]$mysql.WaitForExit(10000)}catch{if(-not $mysql.HasExited){$mysql.Kill();[void]$mysql.WaitForExit(10000)}}}
 } finally {
  try { Restore-ProcessEnvironmentSnapshot -Snapshot $prior }
  finally { $rootSecret=$null;$appSecret=$null }
 }
}

if($backend -and -not $backend.HasExited){throw '本次测试后端未退出'}
if($mysql -and -not $mysql.HasExited){throw '本次隔离MySQL未退出'}
} finally { Pop-Location }
