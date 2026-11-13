param(
  [Parameter(Mandatory)][string]$MySqlHome,
  [int]$Port = 0,
  [string]$MavenRepository,
  [switch]$Offline
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$repoRoot = (Get-LocalDevPaths).Repo
$MySqlHome = (Resolve-Path -LiteralPath $MySqlHome).Path
$mysqld = Join-Path $MySqlHome 'bin/mysqld.exe'
$version = Invoke-PrivateNative -Executable $mysqld -Arguments @('--no-defaults','--version')
if ($version.ExitCode -ne 0 -or $version.Out -notmatch '8[.]4[.]') { throw '需要 MySQL 8.4 程序目录。' }
if ($Port -eq 0) {
  $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback,0)
  try { $listener.Start(); $Port=$listener.LocalEndpoint.Port } finally { $listener.Stop() }
}
if ($Port -lt 1024 -or $Port -gt 65535 -or (Test-LocalPort $Port)) { throw '测试端口不合法或已占用，不会停止其他实例。' }
$suffix = [guid]::NewGuid().ToString('N').Substring(0,12)
$database = "c_cancellation_$suffix"
$runRoot = Join-Path $repoRoot ".local/c-cancellation-tests/$suffix"
$data = Join-Path $runRoot 'data'
$config = Join-Path $runRoot 'my.ini'
[void](New-Item -ItemType Directory -Path $runRoot)
$baseUnix = $MySqlHome.Replace([char]92,[char]47)
$dataUnix = $data.Replace([char]92,[char]47)
$errorUnix = (Join-Path $runRoot 'mysql.log').Replace([char]92,[char]47)
@"
[mysqld]
basedir="$baseUnix"
datadir="$dataUnix"
port=$Port
bind-address=127.0.0.1
mysqlx=OFF
skip-log-bin
performance-schema=ON
skip-log-bin
character-set-server=utf8mb4
default-storage-engine=InnoDB
log-error="$errorUnix"
"@ | Set-Content -LiteralPath $config -Encoding utf8
$runtime = [pscustomobject]@{ Home=$MySqlHome; Port=$Port }
$server = $null
$ownsConnectedServer = $false
$rootSecret = ''
$testSecret = $null
$observerSecret = $null
$envNames = @('C_CANCELLATION_MYSQL_TEST','EVENT_CREATION_MYSQL_TEST','CLUB_MANAGEMENT_MYSQL_TEST','CLUB_MANAGEMENT_TEST_URL','CLUB_MANAGEMENT_TEST_USER','CLUB_MANAGEMENT_TEST_PASSWORD','CLUB_MANAGEMENT_OBSERVER_USER','CLUB_MANAGEMENT_OBSERVER_PASSWORD','ACCOUNT_DATABASE_MYSQL_TEST','EVENT_LOCK_MYSQL_TEST','REGISTRATION_STORAGE_MYSQL_TEST','MYSQL_PWD')
$previous = @{}
foreach($key in $envNames) { $previous[$key] = [Environment]::GetEnvironmentVariable($key,'Process') }
try {
  # 空密码初始化不能继承用户已有的 MySQL CLI 密码；关闭本次实例后再恢复。
  $env:MYSQL_PWD = $null
  $env:ACCOUNT_DATABASE_MYSQL_TEST = $null
  $env:EVENT_LOCK_MYSQL_TEST = $null
  $env:REGISTRATION_STORAGE_MYSQL_TEST = $null
  # 全新独立目录初始化，不读取或重置原开发数据库。临时无密码实例只监听本机，随后立即设随机密码。
  $init = Invoke-PrivateNative -Executable $mysqld -Arguments @("--defaults-file=$config",'--initialize-insecure')
  if ($init.ExitCode -ne 0) { throw '隔离 MySQL 初始化失败；日志保留在忽略目录。' }
  $server = Start-Process -FilePath $mysqld -ArgumentList @("--defaults-file=`"$config`"") -WindowStyle Hidden -PassThru
  $ready = $false
  for($i=0; $i -lt 120; $i++) {
    if ($server.HasExited) { throw '隔离 MySQL 提前退出。' }
    if(Test-LocalPort $Port) { $ready=$true; break }
    Start-Sleep -Milliseconds 250
  }
  if(-not $ready) { throw '隔离 MySQL 启动超时。' }
  # 端口可能在初始化期间被占用；改变口令前确认连接确属本次数据目录。
  $actualData = Invoke-LocalSql $runtime 'root' '' 'SELECT @@datadir;'
  $actualPath = [IO.Path]::GetFullPath($actualData).TrimEnd([char]92,[char]47)
  $expectedPath = [IO.Path]::GetFullPath($data).TrimEnd([char]92,[char]47)
  if($server.HasExited -or -not [StringComparer]::OrdinalIgnoreCase.Equals($actualPath,$expectedPath)) {
    throw '连接的数据目录不是本次隔离实例，拒绝修改账号。'
  }
  $ownsConnectedServer = $true
  $nextRootSecret = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' '' "ALTER USER 'root'@'localhost' IDENTIFIED BY '$nextRootSecret';")
  $rootSecret = $nextRootSecret
  $nextRootSecret = $null
  $testSecret = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' $rootSecret "CREATE DATABASE $database; CREATE USER 'club_management_test'@'127.0.0.1' IDENTIFIED BY '$testSecret'; GRANT ALL PRIVILEGES ON $database.* TO 'club_management_test'@'127.0.0.1'; ")
  # 仅观测账号可读锁依赖元数据，不给业务账号全局观测权限。
  $observerSecret = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' $rootSecret "CREATE USER 'event_creation_observer'@'127.0.0.1' IDENTIFIED BY '$observerSecret'; GRANT SELECT ON performance_schema.data_lock_waits TO 'event_creation_observer'@'127.0.0.1'; GRANT SELECT ON performance_schema.data_locks TO 'event_creation_observer'@'127.0.0.1'; GRANT SELECT ON performance_schema.threads TO 'event_creation_observer'@'127.0.0.1';")
  $env:CLUB_MANAGEMENT_OBSERVER_USER = 'event_creation_observer'
  $env:CLUB_MANAGEMENT_OBSERVER_PASSWORD = $observerSecret
  $env:CLUB_MANAGEMENT_MYSQL_TEST = $null
  $env:EVENT_CREATION_MYSQL_TEST = $null
  $env:C_CANCELLATION_MYSQL_TEST = 'true'
  $env:CLUB_MANAGEMENT_TEST_URL = "jdbc:mysql://127.0.0.1:$Port/${database}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true"
  $env:CLUB_MANAGEMENT_TEST_USER = 'club_management_test'
  $env:CLUB_MANAGEMENT_TEST_PASSWORD = $testSecret
  $settings = Join-Path $repoRoot 'tools/maven-central-settings.xml'
  $mavenArgs = @('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings)
  if($MavenRepository) { $mavenArgs += "-Dmaven.repo.local=$MavenRepository" }
  if($Offline) { $mavenArgs += '-o' }
  $mavenArgs += @('-Dtest=EventCancellationProductionMySqlTest','test')
  # 只清理本次必查测试的生成报告，防止 skipTests 等外部参数使旧报告冒充本次结果。
  $expectedSuites = @{ 'cn.edu.club.event.EventCancellationProductionMySqlTest' = 6 }
  $reportsRoot = Join-Path $repoRoot 'backend/target/surefire-reports'
  if(Test-Path -LiteralPath $reportsRoot) {
    foreach($suite in $expectedSuites.Keys) {
      $reportFile = Join-Path $reportsRoot "TEST-$suite.xml"
      if(Test-Path -LiteralPath $reportFile) { Remove-Item -LiteralPath $reportFile }
    }
  }
  # 清理已生成的迁移资源，避免目录移动后 Maven 保留旧 V5；不碰源码、JAR或数据库。
  $generatedDb = [IO.Path]::GetFullPath((Join-Path $repoRoot 'backend/target/classes/db'))
  $expectedGeneratedDb = [IO.Path]::GetFullPath((Join-Path $repoRoot 'backend/target/classes/db'))
  $targetRoot = [IO.Path]::GetFullPath((Join-Path $repoRoot 'backend/target')) + [IO.Path]::DirectorySeparatorChar
  if ($generatedDb -ne $expectedGeneratedDb -or -not $generatedDb.StartsWith($targetRoot, [StringComparison]::OrdinalIgnoreCase)) { throw '生成资源清理路径异常' }
  if (Test-Path -LiteralPath $generatedDb) { Remove-Item -LiteralPath $generatedDb -Recurse -Force }
  Push-Location (Join-Path $repoRoot 'backend')
  try {
    & mvn.cmd @mavenArgs 2>&1 | Tee-Object -FilePath (Join-Path $runRoot 'maven.log')
    if($LASTEXITCODE -ne 0) { throw '活动取消测试失败，检查本次隔离日志。' }
  } finally { Pop-Location }
  $summaries = @(foreach($suite in $expectedSuites.Keys) {
    $reportFile = Join-Path $reportsRoot "TEST-$suite.xml"
    if(-not(Test-Path -LiteralPath $reportFile)) { throw "本次报告缺失：$suite" }
    [xml]$report = Get-Content -LiteralPath $reportFile -Raw
    [pscustomobject]@{ suite=$report.testsuite.name; tests=[int]$report.testsuite.tests; failures=[int]$report.testsuite.failures; errors=[int]$report.testsuite.errors; skipped=[int]$report.testsuite.skipped }
  })
  foreach($suite in $expectedSuites.Keys) {
    $actual = @($summaries | Where-Object suite -eq $suite)
    if($actual.Count -ne 1 -or $actual[0].tests -ne $expectedSuites[$suite] -or
       $actual[0].skipped -ne 0 -or $actual[0].failures -ne 0 -or $actual[0].errors -ne 0) {
      throw "本次测试未完整执行：$suite"
    }
  }
  [pscustomobject]@{baseline=(git -C $repoRoot rev-parse HEAD); suites=$summaries; database=$database; scope='C production invalidation service MySQL, not HTTP or CI'} | ConvertTo-Json -Depth 8 | Set-Content (Join-Path $runRoot 'summary.json')
  Write-Host "验证完成，隔离证据：$runRoot"
} finally {
  try {
    if($server -and -not $server.HasExited) {
      try {
        if(-not $ownsConnectedServer){throw '未确认连接归属，仅清理本脚本实例'}
        $stop = Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqladmin.exe') -Arguments @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$Port",'--user=root','shutdown') -Password $rootSecret
        if($stop.ExitCode -ne 0 -or -not $server.WaitForExit(30000)) { throw '正常关闭失败' }
      } catch {
        # 只终止本脚本Start-Process返回的实例，不枚举或停止其他MySQL进程。
        if(-not $server.HasExited) { $server.Kill(); if(-not $server.WaitForExit(10000)){throw '本次测试实例未能退出'} }
        Write-Warning '本次隔离实例已通过进程句柄关闭；其数据目录和日志保留供检查。'
      }
    }
  } finally {
    try { Restore-ProcessEnvironmentSnapshot -Snapshot $previous }
    finally { $rootSecret=$null; $testSecret=$null; $observerSecret=$null }
  }
}

if(-not $server.HasExited){throw 'isolated instance remains'}
foreach($key in $envNames){if([Environment]::GetEnvironmentVariable($key,'Process') -cne $previous[$key]){throw 'environment not restored'}}
$summary=Get-Content (Join-Path $runRoot 'summary.json') -Raw | ConvertFrom-Json
$summary | Add-Member isolatedInstanceStopped $true
$summary | Add-Member environmentRestored $true
$summary | Add-Member cleanupChecksPassed $true
$summary | Add-Member mysqlVersion $version.Out.Trim()
$log=Get-Content (Join-Path $runRoot 'maven.log') -Raw
$summary | Add-Member lockWaitEvidence @([regex]::Matches($log,'EVENT_CANCELLATION_LOCK_WAIT_EVIDENCE=([^\r\n]+)') | ForEach-Object {$_.Groups[1].Value | ConvertFrom-Json})
$files=@(Get-ChildItem (Join-Path $repoRoot 'backend/src/main/java') -Recurse -Filter *.java | ForEach-Object {[IO.Path]::GetRelativePath($repoRoot,$_.FullName).Replace('\','/')})
$files+=@(Get-ChildItem (Join-Path $repoRoot 'backend/src/main/resources/db/migration') -Filter V*.sql | ForEach-Object {[IO.Path]::GetRelativePath($repoRoot,$_.FullName).Replace('\','/')})
$files+=@('backend/src/test/java/cn/edu/club/event/EventCancellationProductionMySqlTest.java','scripts/Test-CEventCancellation.ps1')
$summary | Add-Member verificationSources @($files | ForEach-Object {[pscustomobject]@{file=$_;sha256=(Get-FileHash -LiteralPath (Join-Path $repoRoot $_)).Hash}})
$summary | Add-Member hashScope 'verification-end source snapshot; not before-after comparison'
$summary | ConvertTo-Json -Depth 10 | Set-Content (Join-Path $runRoot 'summary.json') -Encoding utf8
$evidence=Join-Path $repoRoot 'docs/verification/C-event-cancellation-production'
[void](New-Item -ItemType Directory -Path $evidence -Force)
Copy-Item (Join-Path $runRoot 'maven.log') (Join-Path $evidence 'maven-output.txt')
Copy-Item (Join-Path $runRoot 'summary.json') (Join-Path $evidence 'summary.json')
