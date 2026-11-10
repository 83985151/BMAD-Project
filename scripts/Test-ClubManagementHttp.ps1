param([Parameter(Mandatory)][string]$MySqlHome)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$repoRoot=(Get-LocalDevPaths).Repo
Push-Location $repoRoot
try {
$reviewRoot=(Get-Location).Path
$proof=Join-Path $reviewRoot ('.local/club-http-tests/'+[guid]::NewGuid().ToString('N'))
[void](New-Item -ItemType Directory -Path $proof -Force)
function FreePort { $l=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0);try{$l.Start();return $l.LocalEndpoint.Port}finally{$l.Stop()} }
$dbPort=FreePort;$apiPort=FreePort
$MySqlHome=(Resolve-Path -LiteralPath $MySqlHome).Path
$credentialSet='club-http-'+[guid]::NewGuid().ToString('N').Substring(0,24)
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
  if($Session){[void]$Session.Headers.Remove('X-CSRF-TOKEN')}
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
 Check 'migration-v1-through-v5' ((Count 'SELECT COUNT(*) FROM flyway_schema_history WHERE success=1 AND version IN (1,2,3,4,5);') -eq 5)
 Check 'formal-roles-preserved' ((Count "SELECT COUNT(*) FROM app_role WHERE role_code='ORGANIZER';") -eq 0 -and (Count "SELECT COUNT(*) FROM app_user WHERE username='dev_manager' AND role_code='CLUB_MANAGER';") -eq 1)
 Check 'anonymous-admin-list-401' ((Http '/api/admin/clubs').StatusCode -eq 401)
 foreach($role in @('student','manager')){
  $actor=$sessions[$role];$before=Count 'SELECT COUNT(*) FROM club;'
  Check "$role-admin-read-forbidden" ((Http '/api/admin/clubs' 'GET' $actor.web).StatusCode -eq 403)
  $r=Http '/api/admin/clubs' 'POST' $actor.web @{'X-CSRF-TOKEN'=$actor.token} '{"name":"forbidden","description":""}'
  Check "$role-direct-create-forbidden-without-write" ($r.StatusCode -eq 403 -and (Count 'SELECT COUNT(*) FROM club;') -eq $before)
 }
 $noCsrf=Http '/api/admin/clubs' 'POST' $admin.web @{} '{"name":"csrf forbidden"}'
 Check 'admin-missing-csrf-rejected' ($noCsrf.StatusCode -eq 403 -and (Count 'SELECT COUNT(*) FROM club;') -eq 0)
 $invalid=AsAdmin '/api/admin/clubs' 'POST' @{name=' ';description=''}
 Check 'invalid-name-no-persistence' ($invalid.StatusCode -eq 400 -and (Count 'SELECT COUNT(*) FROM club;') -eq 0)
 $created=AsAdmin '/api/admin/clubs' 'POST' @{name='  棋社  ';description='测试简介'}
 $club=$created.Content|ConvertFrom-Json;$clubId=$club.clubId
 Check 'admin-create-and-normalize-string-id' ($created.StatusCode -in @(200,201) -and $clubId -is [string] -and $club.name -eq '棋社')
 Check 'database-persistence-after-create' ((Count "SELECT COUNT(*) FROM club WHERE club_id=$clubId AND name='棋社';") -eq 1)
 $updated=AsAdmin "/api/admin/clubs/$clubId" 'PUT' @{name='Chess';description='修改后简介'}
 Check 'admin-edit-persisted' ($updated.StatusCode -eq 200 -and (Count "SELECT COUNT(*) FROM club WHERE club_id=$clubId AND name='Chess';") -eq 1)
 $second=AsAdmin '/api/admin/clubs' 'POST' @{name='音乐社';description=''};$secondId=($second.Content|ConvertFrom-Json).clubId
 $conflict=AsAdmin '/api/admin/clubs' 'POST' @{name='CHESS';description=''}
 Check 'case-insensitive-name-conflict' ($conflict.StatusCode -eq 409 -and (Count 'SELECT COUNT(*) FROM club;') -eq 2)
 $managerId=$manager.identity.userId
 $assign=AsAdmin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$clubId}
 Check 'manager-assignment-persisted' ($assign.StatusCode -in @(200,204) -and (Count "SELECT COUNT(*) FROM club_organizer WHERE user_id=$managerId AND club_id=$clubId;") -eq 1)
 $list=AsAdmin '/api/admin/club-managers';$rows=@($list.Content|ConvertFrom-Json);$row=@($rows|Where-Object userId -eq $managerId)
 Check 'manager-list-no-hash-string-ids' ($list.StatusCode -eq 200 -and $row.Count -eq 1 -and $row[0].userId -is [string] -and $row[0].clubId -eq $clubId -and $list.Content -notmatch 'password|hash')
 $move=AsAdmin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$secondId}
 $list=AsAdmin '/api/admin/club-managers';$row=@($list.Content|ConvertFrom-Json|Where-Object userId -eq $managerId)
 Check 'membership-change-next-read-without-relogin' ($move.StatusCode -in @(200,204) -and $row[0].clubId -eq $secondId -and (Count "SELECT COUNT(*) FROM club_organizer WHERE user_id=$managerId;") -eq 1)
 $wrongRole=AsAdmin "/api/admin/club-managers/$($student.identity.userId)/membership" 'PUT' @{clubId=$clubId}
 Check 'wrong-role-target-no-membership' ($wrongRole.StatusCode -eq 400 -and (Count "SELECT COUNT(*) FROM club_organizer WHERE user_id=$($student.identity.userId);") -eq 0)
 $badTarget=AsAdmin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId='9223372036854775807'}
 Check 'missing-target-retains-membership' ($badTarget.StatusCode -eq 404 -and (Count "SELECT COUNT(*) FROM club_organizer WHERE user_id=$managerId AND club_id=$secondId;") -eq 1)
 [void](AsAdmin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$clubId})
 # 只在此可丢弃数据库准备活动/报名历史，以检验停用无级联修改。
 [void](Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; INSERT INTO club_event(club_id,lifecycle,deadline,capacity) VALUES ($clubId,'PUBLISHED','2030-01-01',10); INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at) SELECT event_id,$($student.identity.userId),1,1,'EFFECTIVE',UTC_TIMESTAMP(3) FROM club_event WHERE club_id=$clubId; INSERT INTO registration_history(registration_id,round_no,version_after,action,to_state,occurred_at) SELECT registration_id,1,1,'REGISTER','EFFECTIVE',UTC_TIMESTAMP(3) FROM registration_current;")
 $disable=AsAdmin "/api/admin/clubs/$clubId/disable" 'POST'
 Check 'soft-disable-persisted' ($disable.StatusCode -in @(200,204) -and (Count "SELECT COUNT(*) FROM club WHERE club_id=$clubId AND status='DISABLED';") -eq 1)
 Check 'disable-preserves-membership-account-event-registration-history' ((Count "SELECT COUNT(*) FROM club_organizer WHERE user_id=$managerId AND club_id=$clubId;") -eq 1 -and (Count "SELECT COUNT(*) FROM app_user WHERE user_id=$managerId AND account_status='ACTIVE';") -eq 1 -and (Count "SELECT COUNT(*) FROM club_event WHERE club_id=$clubId AND lifecycle='PUBLISHED';") -eq 1 -and (Count "SELECT COUNT(*) FROM registration_current WHERE state='EFFECTIVE';") -eq 1 -and (Count 'SELECT COUNT(*) FROM registration_history;') -eq 1)
 $duplicate=AsAdmin '/api/admin/clubs' 'POST' @{name='chess';description=''}
 Check 'disabled-name-still-reserved' ($duplicate.StatusCode -eq 409)
 $rename=AsAdmin "/api/admin/clubs/$clubId" 'PUT' @{name='释放旧名称';description=''}
 Check 'disabled-name-cannot-be-released' ($rename.StatusCode -eq 409)
 $unassign=AsAdmin "/api/admin/club-managers/$managerId/membership" 'PUT' @{clubId=$null}
 Check 'unassignment-next-read' ($unassign.StatusCode -in @(200,204) -and (Count "SELECT COUNT(*) FROM club_organizer WHERE user_id=$managerId;") -eq 0)
 $reload=@((AsAdmin '/api/admin/clubs').Content|ConvertFrom-Json)
 Check 'reload-retains-edits-and-status' (@($reload|Where-Object {$_.clubId -eq $clubId -and $_.name -eq 'Chess' -and $_.status -eq 'DISABLED'}).Count -eq 1)
 [pscustomobject]@{date=(Get-Date -Format o);scope='Story1.3真实Session/CSRF和独立MySQL端到端检查';checks=$checks;existingProjectDatabaseTouched=$false}|ConvertTo-Json -Depth 6|Set-Content (Join-Path $proof 'http-summary.json') -Encoding utf8
 Write-Host "社团HTTP验证完成：$($checks.Count)项；证据：$proof"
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
