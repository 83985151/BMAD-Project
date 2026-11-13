param([Parameter(Mandatory)][string]$MySqlHome)
$PendingEdit=$false
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$repoRoot=(Get-LocalDevPaths).Repo
Push-Location $repoRoot
try {
$reviewRoot=(Get-Location).Path
$proof=Join-Path 'C:/Windows/Temp' ('c-query-performance/'+[guid]::NewGuid().ToString('N'))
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
$gitDirArgument = '-C'; $unused=$null
$revision = (& git -C $repoRoot rev-parse HEAD).Trim()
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
  Check "$role-real-database-login" ($response.StatusCode -eq 200 -and ($response.Content|ConvertFrom-Json).role -eq $role.ToUpperInvariant())
  $token=((Http '/api/auth/csrf' 'GET' $session).Content|ConvertFrom-Json).token
  $sessions[$role]=@{web=$session;token=$token;identity=($response.Content|ConvertFrom-Json)}
  $body=$null;$secret=$null
 }
 $student=$sessions['student']
 function Count([string]$sql){[int](Invoke-LocalSql $runtime 'club_dev' $appSecret "USE club_events; $sql")}
 $sql="USE club_events; INSERT INTO club(name,description,status,created_at,updated_at) VALUES('Performance Club','','ACTIVE',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3));"
 # SQL fixture is test-only; never writes a development database.
 $clubColumns=Invoke-LocalSql $runtime 'club_dev' $appSecret 'USE club_events; SHOW COLUMNS FROM club;'
 $sql="USE club_events; INSERT INTO club(name,description,status,created_at,updated_at) VALUES('Performance Club','','ACTIVE',UTC_TIMESTAMP(3),UTC_TIMESTAMP(3));"
 [void](Invoke-LocalSql $runtime 'club_dev' $appSecret $sql)
 $clubId=Count 'SELECT MIN(club_id) FROM club;'
 $values=for($i=1;$i -le 1000;$i++){$state=if($i -le 800){'PUBLISHED'}else{'PENDING_REVIEW'};$title=if($i -le 100){"FixedKeyword $i"}else{"Activity $i"};"($clubId,'$state',0,'2090-01-01',50,'$title','Performance fixture content','Room','2090-01-02',UTC_TIMESTAMP(3))"}
 [void](Invoke-LocalSql $runtime 'club_dev' $appSecret ("USE club_events; INSERT INTO club_event(club_id,lifecycle,registration_closed,deadline,capacity,title,content,location,starts_at,created_at) VALUES "+($values -join ',')+';'))
 Check 'fixture-count' ((Count 'SELECT COUNT(*) FROM club_event;') -eq 1000)
 Check 'content-valid' ((Count 'SELECT COUNT(*) FROM club_event WHERE CHAR_LENGTH(content)>5000;') -eq 0)
 Check 'empty-registration' ((Count 'SELECT COUNT(*) FROM registration_current;') -eq 0)
 $list=(Http '/api/student/events?page=0&size=20' 'GET' $student.web).Content|ConvertFrom-Json
 Check 'visible-list-800' ($list.totalElements -eq 800 -and $list.items.Count -eq 20)
 $search=(Http '/api/student/events?page=0&size=20&keyword=FixedKeyword' 'GET' $student.web).Content|ConvertFrom-Json
 Check 'search-100' ($search.totalElements -eq 100)
 $id=$list.items[0].eventId
 $detail=(Http "/api/student/events/$id" 'GET' $student.web).Content|ConvertFrom-Json
 Check 'detail-empty-occupancy' ($detail.occupiedCount -eq 0 -and $detail.remainingCapacity -eq 50 -and $detail.eventId -eq $id)
 Check 'hidden-detail-404' ((Http '/api/student/events/1000' 'GET' $student.web).StatusCode -eq 404)
 $rows=[Collections.Generic.List[object]]::new();$groups=[Collections.Generic.List[object]]::new()
 foreach($g in @(@{name='list';path='/api/student/events?page=0&size=20'},@{name='search';path='/api/student/events?page=0&size=20&keyword=FixedKeyword'},@{name='detail';path="/api/student/events/$id"})){
  for($i=1;$i -le 100;$i++){
   $start=[Diagnostics.Stopwatch]::GetTimestamp();$status=$null;$errorType=$null;$ok=$false
   try{$r=Http $g.path 'GET' $student.web;$end=[Diagnostics.Stopwatch]::GetTimestamp();$status=[int]$r.StatusCode;$v=$r.Content|ConvertFrom-Json;$ok=$status -eq 200 -and $(if($g.name -eq 'detail'){$v.eventId -eq $id -and $v.occupiedCount -eq 0}else{$v.items.Count -eq 20 -and $v.totalElements -eq $(if($g.name -eq 'list'){800}else{100})});if(-not $ok){$errorType='HTTP_OR_SEMANTIC_FAILURE'}}catch{$end=[Diagnostics.Stopwatch]::GetTimestamp();$errorType=$_.Exception.GetType().Name}
   $ms=($end-$start)*1000.0/[Diagnostics.Stopwatch]::Frequency
   $rows.Add([pscustomobject]@{group=$g.name;sequence=$i;path=$g.path;plannedTicks=$start;sentTicks=$start;receivedTicks=$end;elapsedMs=$ms;status=$status;success=$ok;failure=$errorType})
  }
  $sample=@($rows|Where-Object group -eq $g.name);$sorted=@($sample|ForEach-Object{if($_.success){$_.elapsedMs}else{[double]::PositiveInfinity}}|Sort-Object);$p95=$sorted[94]
  $groups.Add([pscustomobject]@{group=$g.name;samples=$sample.Count;failures=@($sample|Where-Object {-not $_.success}).Count;p95Ms=$(if([double]::IsInfinity($p95)){$null}else{$p95});p95Infinite=[double]::IsInfinity($p95);p95Within2000ms=($p95 -le 2000)})
 }
 $out=Join-Path $repoRoot 'docs/verification/C-query-performance';[void](New-Item -ItemType Directory -Path $out -Force)
 $rows|ForEach-Object{$_|ConvertTo-Json -Compress}|Set-Content (Join-Path $out 'requests.jsonl') -Encoding utf8
 [pscustomobject]@{revision=$revision;mysql=$mysqlVersion.Out;java="Java 17+35-LTS-2724; HotSpot 64-bit";timeoutSeconds=10;activities=1000;published=800;pendingReview=200;keyword='FixedKeyword';keywordMatches=100;registrations=0;groups=$groups;checks=$checks;sourceSha256=$sourceHash;artifactSha256=$artifactHash;privateDiagnostics=$proof}|ConvertTo-Json -Depth 8|Set-Content (Join-Path $out 'summary.json') -Encoding utf8
 Write-Host ($groups|ConvertTo-Json -Compress)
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
[pscustomobject]@{backendStopped=$backend.HasExited;mysqlStopped=$mysql.HasExited;environmentRestored=$true}|ConvertTo-Json|Set-Content (Join-Path $out 'cleanup.json') -Encoding utf8
} finally { Pop-Location }
