#requires -Version 7.5
param(
  [ValidateSet('Prepare','Start','Verify','Reset','Stop')][string]$Action = 'Verify',
  [ValidatePattern('^[a-z0-9-]{1,40}$')][string]$Name = 'q14',
  [string]$MySqlHome,
  [string]$JavaHome = 'C:/Program Files/Java/jdk-17.0.18',
  [string]$Revision = 'HEAD',
  [switch]$Offline
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$repo = (Get-LocalDevPaths).Repo
$folder = Join-Path $repo ".local/story32-environment/$Name"
$stateFile = Join-Path $folder 'runtime.json'
$state = $null; $lock = $null; $keepRunning = $false
$cleanupNeeded = $false; $existingProcesses = @()
$prior = @{}; foreach ($key in @('DB_URL','DB_USERNAME','DB_PASSWORD','MYSQL_PWD','JAVA_HOME','PATH','S32_OWNER_ID','TEMP','TMP')) {
  $prior[$key] = [Environment]::GetEnvironmentVariable($key,'Process')
}
function Write-Json($path, $value) {
  [IO.File]::WriteAllText($path, ($value | ConvertTo-Json -Depth 12), [Text.UTF8Encoding]::new($false))
}
function Native($exe, [string[]]$argv, [string]$inputText = '', [string]$password = '') {
  $info = [Diagnostics.ProcessStartInfo]::new(); $info.FileName = $exe; $info.WorkingDirectory = (Get-Location).Path
  $info.UseShellExecute = $false; $info.CreateNoWindow = $true
  $info.RedirectStandardInput = $true; $info.RedirectStandardOutput = $true; $info.RedirectStandardError = $true
  $info.StandardInputEncoding = [Text.UTF8Encoding]::new($false)
  $info.StandardOutputEncoding = [Text.UTF8Encoding]::new($false)
  foreach ($arg in $argv) { $info.ArgumentList.Add($arg) }
  $info.Environment['MYSQL_PWD'] = $password
  $p = [Diagnostics.Process]::new(); $p.StartInfo = $info
  try {
    [void]$p.Start(); $out = $p.StandardOutput.ReadToEndAsync(); $err = $p.StandardError.ReadToEndAsync()
    $p.StandardInput.Write($inputText); $p.StandardInput.Close()
    if (-not $p.WaitForExit(120000)) { $p.Kill($true); throw '准备子进程超时' }
    $answer = $out.GetAwaiter().GetResult(); [void]$err.GetAwaiter().GetResult()
    if ($p.ExitCode -ne 0) { throw "准备子进程失败(exit=$($p.ExitCode))；敏感诊断已隐藏" }
    return $answer.Trim()
  } finally { $p.Dispose() }
}
function Sql([string]$query, [string]$password = '') {
  if (-not $password) { $password = Get-PlainCredential (Join-Path $folder 'root.xml') }
  Native (Join-Path $state.mysqlHome 'bin/mysql.exe') @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$($state.dbPort)",'--user=root','--default-character-set=utf8mb4','--batch','--skip-column-names') $query $password
}
function Free-Port {
  do { $socket = [Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
    try { $socket.Start(); $portNumber = $socket.LocalEndpoint.Port } finally { $socket.Stop() }
  } while ($portNumber -in @(3306,3307,8080,5173))
  return $portNumber
}
function Assert-Sources {
  $manifest=Get-Content -Raw (Join-Path $folder 'source-manifest.json') | ConvertFrom-Json
  foreach ($file in $manifest.files) {
    $path=Join-Path $folder "source/$($file.path)"
    if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant() -cne $file.sha256) { throw '固定源码快照发生变化' }
  }
}
function Owned-Processes([string]$kind) {
  $expected = if ($kind -eq 'mysql') { $state.config } else { $state.jar }
  $exeName = if ($kind -eq 'mysql') { 'mysqld.exe' } else { 'java.exe' }
  @(Get-CimInstance Win32_Process -Filter "Name='$exeName'" | Where-Object {
    $_.CommandLine -and ($_.CommandLine.Contains('"' + $expected + '"') -or $_.CommandLine.Contains($expected + ' '))
  })
}
function Assert-Instance {
  $actual = (Sql 'SELECT @@datadir,@@port;') -split "`t"
  if ($actual.Count -ne 2 -or [int]$actual[1] -ne $state.dbPort -or
      [IO.Path]::GetFullPath($actual[0]).TrimEnd('\','/') -ne [IO.Path]::GetFullPath($state.data).TrimEnd('\','/')) {
    throw '端口或datadir不属于本隔离环境；拒绝操作'
  }
  if ((Sql 'SELECT owner_id FROM club_events.s32_fixture_owner;') -cne $state.ownerId) { throw '数据库归属标记不匹配' }
}
function Start-Database {
  if (-not (Test-LocalPort $state.dbPort)) {
    [void](Start-Process (Join-Path $state.mysqlHome 'bin/mysqld.exe') -ArgumentList @("--defaults-file=`"$($state.config)`"") -WindowStyle Hidden -PassThru)
    $script:cleanupNeeded = $true
    for ($i=0; $i -lt 100 -and -not (Test-LocalPort $state.dbPort); $i++) { Start-Sleep -Milliseconds 200 }
  }
  Assert-Instance
}
function Stop-Owned([switch]$Incomplete, [switch]$PreserveExisting) {
  if (-not $state) { return }
  # 启动器退出不代表mysqld子进程已退出。独立扫描，并在操作前复核PID/创建时间/命令行。
  foreach ($kind in @('boot','mysql')) {
    foreach ($p in (Owned-Processes $kind)) {
      if ($PreserveExisting -and @($existingProcesses | Where-Object { $_.ProcessId -eq $p.ProcessId -and $_.CreationDate -eq $p.CreationDate }).Count) { continue }
      $live = Get-CimInstance Win32_Process -Filter "ProcessId=$($p.ProcessId)"
      if ($live.CreationDate -ne $p.CreationDate -or $live.CommandLine -cne $p.CommandLine) { throw '进程身份变化；拒绝停止' }
      if ($kind -eq 'mysql' -and (Test-LocalPort $state.dbPort)) {
        try {
          Assert-Instance
          [void](Sql 'SHUTDOWN;')
          for ($i=0; $i -lt 100 -and (Get-Process -Id $p.ProcessId -ErrorAction SilentlyContinue); $i++) { Start-Sleep -Milliseconds 100 }
        } catch { if (-not $Incomplete) { throw } }
      }
      $live = Get-CimInstance Win32_Process -Filter "ProcessId=$($p.ProcessId)"
      if ($live) {
        if ($live.CreationDate -ne $p.CreationDate -or $live.CommandLine -cne $p.CommandLine) { throw '进程身份变化' }
        Stop-Process -Id $p.ProcessId -Force
      }
    }
  }
  $remaining=@(Owned-Processes 'mysql') + @(Owned-Processes 'boot')
  if ($PreserveExisting) { $remaining=@($remaining | Where-Object { $id=$_.ProcessId; -not @($existingProcesses | Where-Object { $_.ProcessId -eq $id }).Count }) }
  if ($remaining.Count) { throw '本次启动的隔离进程清理后仍有残留' }
}
function Accounts([switch]$Verify) {
  $env:S32_OWNER_ID = $state.ownerId
  $lines = foreach ($account in $state.accounts) { "$account`t$(Get-PlainCredential (Join-Path $folder "accounts/$account.xml"))" }
  $cliArgs = @('-cp', (Join-Path $folder 'libs/BOOT-INF/lib/*'), (Join-Path $folder 'Story32Accounts.java'))
  if ($Verify) { $cliArgs += 'verify' }
  [void](Native (Join-Path $JavaHome 'bin/java.exe') $cliArgs ($lines -join "`n"))
}
function Verify-Migrations {
  Assert-Sources
  $helper=Join-Path $folder 'Story32Migrations.java'
  if (-not $state.PSObject.Properties['migrationHelperSHA256'] -or
      (Get-FileHash -LiteralPath $helper -Algorithm SHA256).Hash.ToLowerInvariant() -cne $state.migrationHelperSHA256) {
    throw '迁移核验工具缺失或哈希变化；保留旧环境，使用新版工具和新Name准备'
  }
  if (-not $state.PSObject.Properties['accountsHelperSHA256'] -or
      (Get-FileHash -LiteralPath (Join-Path $folder 'Story32Accounts.java') -Algorithm SHA256).Hash.ToLowerInvariant() -cne $state.accountsHelperSHA256) {
    throw '账号夹具工具哈希变化，拒绝继续'
  }
  $output=Native (Join-Path $JavaHome 'bin/java.exe') @('-cp',(Join-Path $folder 'libs/BOOT-INF/lib/*'),$helper,(Join-Path $folder 'source/backend/src/main/resources/db/migration'))
  $json=@($output -split '\r?\n' | Where-Object { $_.StartsWith('S32_MIGRATIONS=') })
  if ($json.Count -ne 1) { throw '迁移核验未返回唯一诊断，拒绝继续' }
  $result=$json[0].Substring('S32_MIGRATIONS='.Length) | ConvertFrom-Json
  Write-Json (Join-Path $folder "migration-check-$([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-ffff')).json") $result
  if (-not $result.validationSuccessful) { throw '固定源码迁移链校验失败；见migration-check记录，未执行repair/migrate' }
  return $result
}
function Reset-Fixture {
  if ((Owned-Processes 'boot').Count) { throw '先Stop；重置时不允许本环境Boot运行' }
  Assert-Instance
  [void](Verify-Migrations)
  $hasReceipts=(Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='club_events' AND table_name='registration_cancellation_request';") -ceq '1'
  $snapshot=[ordered]@{}
  $tables=@('club_event','registration_current','registration_history','registration_request','registration_queue','event_cancellation_history','event_review_history')
  if ($hasReceipts) { $tables+='registration_cancellation_request' }
  foreach ($table in $tables) {
    $snapshot[$table]=Sql "USE club_events; SELECT * FROM $table;"
  }
  Write-Json (Join-Path $folder "before-reset-$([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-ffff')).json") $snapshot
  $q = @'
USE club_events;
START TRANSACTION;
UPDATE club SET status='ACTIVE' WHERE club_id=1;
__CANCEL_RECEIPTS__
DELETE FROM registration_request WHERE event_id IN (1,2);
DELETE h FROM registration_history h JOIN registration_current c ON c.registration_id=h.registration_id WHERE c.event_id IN (1,2);
DELETE FROM registration_current WHERE event_id IN (1,2);
DELETE FROM registration_queue WHERE event_id IN (1,2);
DELETE FROM event_cancellation_history WHERE event_id IN (1,2);
DELETE FROM event_review_history WHERE event_id IN (1,2);
DELETE FROM club_event WHERE event_id IN (1,2);
INSERT INTO club_event(event_id,club_id,lifecycle,registration_closed,deadline,capacity,title,content,location,starts_at,created_at) VALUES
(1,1,'PUBLISHED',0,'2090-01-01',3,'Q14 有空位活动','隔离受控夹具','测试地点','2090-01-02',UTC_TIMESTAMP(3)),
(2,1,'PUBLISHED',0,'2090-01-01',2,'Q14 满额活动','隔离受控夹具','测试地点','2090-01-02',UTC_TIMESTAMP(3));
INSERT INTO registration_queue(event_id,last_seq) VALUES (1,0),(2,10);
INSERT INTO registration_current(event_id,user_id,round_no,version_no,state,registered_at,wait_seq)
SELECT 2,user_id,1,1,IF(username IN ('s32_seed_1','s32_seed_2'),'EFFECTIVE','WAITLISTED'),UTC_TIMESTAMP(3),
CASE username WHEN 's32_seed_3' THEN 3 WHEN 's32_seed_4' THEN 8 ELSE NULL END FROM app_user WHERE username LIKE 's32_seed_%';
INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq)
SELECT registration_id,1,1,'REGISTER',NULL,state,registered_at,user_id,wait_seq FROM registration_current WHERE event_id=2;
INSERT INTO registration_request(user_id,event_id,action,request_id,intent_type,expected_state,registration_id,success_round,created_at)
SELECT user_id,event_id,'REGISTER',CONCAT('s32-fixture-',user_id),'FIRST','ABSENT',registration_id,1,registered_at FROM registration_current WHERE event_id=2;
COMMIT;
'@
  $q=$q.Replace('__CANCEL_RECEIPTS__',$(if($hasReceipts){'DELETE FROM registration_cancellation_request WHERE event_id IN (1,2);'}else{''}))
  [void](Sql $q)
}
function Verify-Fixture {
  Assert-Instance
  $migrationResult=Verify-Migrations
  Accounts -Verify
  $query = @'
USE club_events;
SELECT COUNT(*) FROM app_user WHERE username REGEXP '^q14_p0[1-6]_r[12]$' AND role_code='STUDENT' AND account_status='ACTIVE';
SELECT COUNT(*) FROM registration_current WHERE user_id IN (SELECT user_id FROM app_user WHERE username REGEXP '^q14_p0[1-6]_r[12]$');
SELECT GROUP_CONCAT(CONCAT(event_id,':',capacity,':',lifecycle,':',registration_closed) ORDER BY event_id) FROM club_event;
SELECT GROUP_CONCAT(CONCAT(event_id,':',last_seq) ORDER BY event_id) FROM registration_queue;
SELECT GROUP_CONCAT(state ORDER BY state) FROM registration_current WHERE event_id=2;
SELECT GROUP_CONCAT(wait_seq ORDER BY wait_seq) FROM registration_current WHERE event_id=2;
SELECT COUNT(*) FROM registration_current WHERE event_id=1;
SELECT COUNT(*) FROM registration_history;
SELECT COUNT(*) FROM registration_request;
SELECT COUNT(*) FROM flyway_schema_history WHERE success=1;
SELECT COUNT(*) FROM registration_history h JOIN registration_current c USING(registration_id)
WHERE h.action='REGISTER' AND h.version_after=c.version_no AND h.round_no=c.round_no AND h.to_state=c.state AND h.wait_seq <=> c.wait_seq;
SELECT COUNT(*) FROM club_event e JOIN club c USING(club_id) WHERE e.event_id IN (1,2) AND c.status='ACTIVE' AND e.deadline>UTC_TIMESTAMP(3) AND e.starts_at>e.deadline AND e.public_cancellation_reason IS NULL;
'@
  $actual = (Sql $query) -split '\r?\n'
  $expected = @('12','0','1:3:PUBLISHED:0,2:2:PUBLISHED:0','1:0,2:10','EFFECTIVE,EFFECTIVE,WAITLISTED,WAITLISTED','3,8','0','4','4',"$(@($migrationResult.migrations).Count)",'4','2')
  $names=@('timed-student-count','timed-students-unused','activity-baseline','queue-high-water','full-states','full-wait-sequences','open-empty','history-count','request-count','successful-migration-count','history-current-correspondence','club-and-future-dates')
  $checks=@(for($i=0;$i -lt $expected.Count;$i++) { @{name=$names[$i];expected=$expected[$i];actual=$(if($i -lt $actual.Count){$actual[$i]}else{$null});passed=($i -lt $actual.Count -and $actual[$i] -ceq $expected[$i])} })
  $checks+=@{name='assertion-result-count';expected=$expected.Count;actual=$actual.Count;passed=($actual.Count -eq $expected.Count)}
  $hasReceipts=(Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='club_events' AND table_name='registration_cancellation_request';") -ceq '1'
  if ($hasReceipts) {
    $receipts=Sql 'USE club_events; SELECT COUNT(*) FROM registration_cancellation_request;'
    $checks+=@{name='cancellation-receipts-empty';expected='0';actual=$receipts;passed=($receipts -ceq '0')}
  }
  Write-Json (Join-Path $folder "fixture-check-$([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-ffff')).json") @{sourceSHA=$state.sourceSHA;checks=$checks}
  $failed=@($checks | Where-Object { -not $_.passed })
  if ($failed.Count) { throw "夹具不符合OPEN/FULL准备基线：$($failed.name -join ', ')；见fixture-check记录，不覆盖已执行证据" }
  $result = @{ scope='B侧隔离准备核验，不是C功能验收或Q14'; sourceSHA=$state.sourceSHA; jarSHA256=$state.jarSHA256; accounts=12; credentialMatches=16; migrations=@($migrationResult.migrations).Count; migrationValidation=$migrationResult; fixtureChecks=$checks; openCapacity=3; fullCapacity=2; occupied=2; waitSeq=@(3,8); highWater=10; expectedNewPosition=3; thisToolPerformedHttpLogin=$false; priorAccountLoginHistory='NOT_OBSERVED'; q14='NOT_RUN'; checkedAt=[DateTimeOffset]::Now.ToString('o') }
  Write-Json (Join-Path $folder "verification-$([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-ffff')).json") $result
}
try {
  if ($Action -eq 'Prepare') {
    if (Test-Path $folder) { throw '隔离目录已存在；不覆盖。请选择新Name或使用现有Verify/Start/Reset/Stop' }
    if (-not $MySqlHome) { throw 'Prepare需要显式MySqlHome，不读取日常数据库配置' }
    $MySqlHome = (Resolve-Path -LiteralPath $MySqlHome).Path
    $sha = (& git -C $repo rev-parse --verify "$Revision^{commit}").Trim()
    if ($LASTEXITCODE -ne 0 -or $sha -notmatch '^[0-9a-f]{40}$') { throw '无法固定源码SHA' }
    [void](New-Item -ItemType Directory $folder)
    $dbPort = Free-Port; do { $apiPort=Free-Port } while ($apiPort -eq $dbPort)
    $state = [pscustomobject]@{ ownerId=[guid]::NewGuid().ToString(); sourceSHA=$sha; mysqlHome=$MySqlHome; dbPort=$dbPort; apiPort=$apiPort; config=(Join-Path $folder 'my.ini'); data=(Join-Path $folder 'data'); jar=(Join-Path $folder 'source/backend/target/club-event-api-0.1.0-SNAPSHOT.jar'); jarSHA256=''; accounts=@(); prepared=$false }
    $state.accounts = @((1..6 | ForEach-Object { $p=$_; 1..2 | ForEach-Object { 'q14_p{0:d2}_r{1}' -f $p,$_ } }) + (1..4 | ForEach-Object { "s32_seed_$_" }))
    Write-Json $stateFile $state
  } else {
    $state = Get-Content -Raw -LiteralPath $stateFile | ConvertFrom-Json
  }
  # 不接受外部URL/任意路径。状态文件中的可操作路径必须严格等于本工具派生的路径。
  if ($state.dbPort -in @(3306,3307,8080,5173) -or $state.apiPort -in @(3306,3307,8080,5173) -or
      $state.dbPort -lt 1024 -or $state.dbPort -gt 65535 -or $state.apiPort -lt 1024 -or $state.apiPort -gt 65535 -or
      $state.dbPort -eq $state.apiPort -or $state.ownerId -notmatch '^[a-f0-9-]{36}$' -or
      $state.config -cne (Join-Path $folder 'my.ini') -or $state.data -cne (Join-Path $folder 'data') -or
      $state.jar -cne (Join-Path $folder 'source/backend/target/club-event-api-0.1.0-SNAPSHOT.jar')) { $state=$null; throw '运行清单不符合隔离路径及端口约束' }
  $lock = [IO.File]::Open((Join-Path $folder '.operation.lock'),'OpenOrCreate','ReadWrite','None')
  $existingProcesses=@(Owned-Processes 'mysql') + @(Owned-Processes 'boot')
  if ($Action -eq 'Stop') { $cleanupNeeded=$true }
  $env:JAVA_HOME = $JavaHome; $env:PATH = "$JavaHome/bin;" + $prior.PATH
  # Windows JDK的选择器初始化会使用临时套接字路径，避免继承宿主过长的沙箱TEMP。
  $shortTemp=Join-Path $repo '.local/s32tmp'
  [void](New-Item -ItemType Directory $shortTemp -Force); $env:TEMP=$shortTemp; $env:TMP=$shortTemp
  $env:DB_URL = "jdbc:mysql://127.0.0.1:$($state.dbPort)/club_events?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true"
  $env:DB_USERNAME='club_dev'
  if ($Action -eq 'Prepare') {
    $zip=Join-Path $folder 'source.zip'
    & git -C $repo archive --format=zip "--output=$zip" $state.sourceSHA backend tools scripts/Initialize-DevAccounts.ps1 scripts/Local-Dev.Common.ps1
    if ($LASTEXITCODE -ne 0) { throw '固定源码导出失败' }
    Expand-Archive -LiteralPath $zip -DestinationPath (Join-Path $folder 'source')
    $sourceRoot=Join-Path $folder 'source'
    $sourceFiles=@(Get-ChildItem -LiteralPath $sourceRoot -File -Recurse | Sort-Object FullName | ForEach-Object {
      @{ path=[IO.Path]::GetRelativePath($sourceRoot,$_.FullName).Replace('\','/'); sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant() }
    })
    Write-Json (Join-Path $folder 'source-manifest.json') @{ sourceSHA=$state.sourceSHA; archiveSHA256=(Get-FileHash $zip -Algorithm SHA256).Hash.ToLowerInvariant(); files=$sourceFiles }
    $settings=Join-Path $folder 'source/tools/maven-central-settings.xml'
    $mvnArgs=@('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings,'-f',(Join-Path $folder 'source/backend/pom.xml'),'-Dmaven.test.skip=true','package')
    if ($Offline) { $mvnArgs=@('-o')+$mvnArgs }
    & mvn.cmd @mvnArgs *> (Join-Path $folder 'build.log')
    if ($LASTEXITCODE -ne 0) { throw '固定源码构建失败，见本地build.log' }
    Assert-Sources
    $state.jarSHA256=(Get-FileHash $state.jar -Algorithm SHA256).Hash.ToLowerInvariant()
    [void](New-Item -ItemType Directory (Join-Path $folder 'libs'))
    Push-Location (Join-Path $folder 'libs')
    try { [void](Native (Join-Path $JavaHome 'bin/jar.exe') @('-xf',$state.jar,'BOOT-INF/lib')) } finally { Pop-Location }
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'fixtures/Story32Accounts.java') -Destination $folder
    Copy-Item -LiteralPath (Join-Path $PSScriptRoot 'fixtures/Story32Migrations.java') -Destination $folder
    $state | Add-Member -NotePropertyName migrationHelperSHA256 -NotePropertyValue (Get-FileHash (Join-Path $folder 'Story32Migrations.java') -Algorithm SHA256).Hash.ToLowerInvariant()
    $state | Add-Member -NotePropertyName accountsHelperSHA256 -NotePropertyValue (Get-FileHash (Join-Path $folder 'Story32Accounts.java') -Algorithm SHA256).Hash.ToLowerInvariant()
    $state | Add-Member -NotePropertyName toolScriptSHA256 -NotePropertyValue (Get-FileHash -LiteralPath $PSCommandPath -Algorithm SHA256).Hash.ToLowerInvariant()
    $config="[mysqld]`nbasedir=`"$($MySqlHome.Replace('\','/'))`"`ndatadir=`"$($state.data.Replace('\','/'))`"`nport=$($state.dbPort)`nbind-address=127.0.0.1`nmysqlx=OFF`nskip-log-bin`ncharacter-set-server=utf8mb4`nlog-error=`"$((Join-Path $folder 'mysql.log').Replace('\','/'))`"`n"
    [IO.File]::WriteAllText($state.config,$config,[Text.UTF8Encoding]::new($false))
    $rootSecret=New-LocalPassword; $appSecret=New-LocalPassword
    Save-LocalCredential (Join-Path $folder 'root.xml') 'root' $rootSecret
    Save-LocalCredential (Join-Path $folder 'app.xml') 'club_dev' $appSecret
    [void](Native (Join-Path $MySqlHome 'bin/mysqld.exe') @("--defaults-file=$($state.config)",'--initialize-insecure'))
    if (Test-LocalPort $state.dbPort) { throw '端口被占用，拒绝初始化连接' }
    [void](Start-Process (Join-Path $MySqlHome 'bin/mysqld.exe') -ArgumentList @("--defaults-file=`"$($state.config)`"") -WindowStyle Hidden -PassThru)
    $cleanupNeeded=$true
    for ($i=0; $i -lt 100 -and -not (Test-LocalPort $state.dbPort); $i++) { Start-Sleep -Milliseconds 200 }
    $initial = Native (Join-Path $MySqlHome 'bin/mysql.exe') @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$($state.dbPort)",'--user=root','--batch','--skip-column-names') 'SELECT @@datadir;'
    if ([IO.Path]::GetFullPath($initial).TrimEnd('\','/') -ne [IO.Path]::GetFullPath($state.data).TrimEnd('\','/')) { throw '新实例datadir不匹配' }
    [void](Native (Join-Path $MySqlHome 'bin/mysql.exe') @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$($state.dbPort)",'--user=root') "ALTER USER 'root'@'localhost' IDENTIFIED BY '$rootSecret'; CREATE DATABASE club_events; CREATE USER 'club_dev'@'127.0.0.1' IDENTIFIED BY '$appSecret'; GRANT ALL ON club_events.* TO 'club_dev'@'127.0.0.1';")
    $env:DB_PASSWORD=$appSecret
    & (Join-Path $folder 'source/scripts/Initialize-DevAccounts.ps1') -GeneratePasswords -SkipBuild -CredentialSet s32 *> (Join-Path $folder 'initialize.log')
    [void](Sql "USE club_events; CREATE TABLE s32_fixture_owner(owner_id CHAR(36) PRIMARY KEY); INSERT INTO s32_fixture_owner VALUES ('$($state.ownerId)');")
    [void](New-Item -ItemType Directory (Join-Path $folder 'accounts'))
    foreach ($account in $state.accounts) { Save-LocalCredential (Join-Path $folder "accounts/$account.xml") $account (New-LocalPassword) }
    Accounts; [void](Sql "USE club_events; INSERT INTO club(club_id,name,status) VALUES(1,'Q14 隔离社团','ACTIVE'); INSERT INTO club_organizer(user_id,club_id) SELECT user_id,1 FROM app_user WHERE username='dev_manager';")
    Reset-Fixture; Verify-Fixture
    $state.prepared=$true; Write-Json $stateFile $state
  } else {
    if ($Action -ne 'Stop' -and -not $state.prepared) { throw '准备未完成；保留失败记录，请选新Name重新Prepare' }
    $env:DB_PASSWORD=Get-PlainCredential (Join-Path $folder 'app.xml')
    if ($Action -in @('Start','Verify','Reset')) { Start-Database }
    if ($Action -eq 'Reset') { Reset-Fixture }
    if ($Action -in @('Verify','Reset')) { Verify-Fixture }
  }
  if ($Action -in @('Prepare','Start')) {
    Assert-Sources
    if ((Get-FileHash $state.jar -Algorithm SHA256).Hash.ToLowerInvariant() -cne $state.jarSHA256) { throw 'JAR哈希变化' }
    if ((Owned-Processes 'boot').Count -or (Test-LocalPort $state.apiPort)) { throw 'Boot已运行或端口被占用，先Stop' }
    $bootRun=[DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-ffff')
    $boot=Start-Process (Join-Path $JavaHome 'bin/java.exe') -ArgumentList @('-jar',"`"$($state.jar)`"",'--server.address=127.0.0.1',"--server.port=$($state.apiPort)") -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $folder "boot-$bootRun.log") -RedirectStandardError (Join-Path $folder "boot-error-$bootRun.log")
    $cleanupNeeded=$true
    $ready=$false
    for ($i=0; $i -lt 120; $i++) {
      try { if ((Invoke-RestMethod "http://127.0.0.1:$($state.apiPort)/api/system/health" -TimeoutSec 2).status -eq 'UP') { $ready=$true; break } } catch {}
      if ($boot.HasExited) { break }; Start-Sleep -Milliseconds 200
    }
    if (-not $ready) { throw '隔离Boot健康检查未通过' }
    Write-Json (Join-Path $folder 'boot-readiness.json') @{ sourceSHA=$state.sourceSHA; jarSHA256=$state.jarSHA256; health='UP'; q14='NOT_RUN'; finalCIntegration=$false }
    $keepRunning=$Action -eq 'Start'
  }
  Write-Output "完成 $Action；本地环境=$folder；Q14仍NOT_RUN"
} finally {
  try {
    if ($state -and $lock -and $cleanupNeeded -and -not $keepRunning) {
      Stop-Owned -Incomplete:(-not $state.prepared) -PreserveExisting:($Action -ne 'Stop')
      Write-Json (Join-Path $folder "cleanup-$([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-ffff')).json") @{ currentInvocationProcessResidue=0; preExistingProcessesPreserved=($Action -ne 'Stop'); dailyDatabaseTouched=$false }
    }
  } finally {
    Restore-ProcessEnvironmentSnapshot $prior
    if ($lock) { $lock.Dispose() }
  }
}
