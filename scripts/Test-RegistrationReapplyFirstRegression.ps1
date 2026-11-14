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
if ($version.ExitCode -ne 0 -or $version.Out -notmatch '8[.]4[.]') { throw '需要MySQL8.4程序目录。' }
if ($Port -eq 0) {
  $listener = [System.Net.Sockets.TcpListener]::new([System.Net.IPAddress]::Loopback,0)
  try { $listener.Start(); $Port=$listener.LocalEndpoint.Port } finally { $listener.Stop() }
}
if ($Port -lt 1024 -or $Port -gt 65535 -or (Test-LocalPort $Port)) { throw '端口不可用，不会停止其他实例。' }
$suffix = [guid]::NewGuid().ToString('N').Substring(0,12)
$database = "c_registration_write_$suffix"
$runRoot = Join-Path $repoRoot ".local/registration-reapply-first-regression-tests/$suffix"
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
$testsPassed = $false
$envNames = @('REGISTRATION_WRITE_MYSQL_TEST','REGISTRATION_WRITE_TEST_URL','REGISTRATION_WRITE_TEST_USER','REGISTRATION_WRITE_TEST_PASSWORD','MYSQL_PWD','REGISTRATION_WRITE_OBSERVER_USER','REGISTRATION_WRITE_OBSERVER_PASSWORD')
$previous = @{}
foreach($key in $envNames) { $previous[$key] = [Environment]::GetEnvironmentVariable($key,'Process') }
try {
try {
  $env:MYSQL_PWD = $null
  $init = Invoke-PrivateNative -Executable $mysqld -Arguments @("--defaults-file=$config",'--initialize-insecure')
  if ($init.ExitCode -ne 0) { throw '新隔离目录初始化失败，日志保留；未操作既有开发库。' }
  $server = Start-Process -FilePath $mysqld -ArgumentList @("--defaults-file=`"$config`"") -WindowStyle Hidden -PassThru
  $ready = $false
  for($i=0; $i -lt 120; $i++) {
    if ($server.HasExited) { throw '隔离实例提前退出。' }
    if(Test-LocalPort $Port) { $ready=$true; break }
    Start-Sleep -Milliseconds 250
  }
  if(-not $ready) { throw '隔离实例启动超时。' }
  $actualData = Invoke-LocalSql $runtime 'root' '' 'SELECT @@datadir;'
  $actualPath = [IO.Path]::GetFullPath($actualData).TrimEnd([char]92,[char]47)
  $expectedPath = [IO.Path]::GetFullPath($data).TrimEnd([char]92,[char]47)
  if($server.HasExited -or -not [StringComparer]::OrdinalIgnoreCase.Equals($actualPath,$expectedPath)) {
    throw '连接数据目录不属于本次实例，拒绝修改账号或建库。'
  }
  $ownsConnectedServer = $true
  $nextRootSecret = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' '' "ALTER USER 'root'@'localhost' IDENTIFIED BY '$nextRootSecret';")
  $rootSecret = $nextRootSecret
  $nextRootSecret = $null
  $testSecret = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' $rootSecret "CREATE DATABASE $database; CREATE USER 'registration_write_test'@'127.0.0.1' IDENTIFIED BY '$testSecret'; GRANT ALL PRIVILEGES ON $database.* TO 'registration_write_test'@'127.0.0.1';")
  $observerSecret = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' $rootSecret "CREATE USER 'registration_write_observer'@'127.0.0.1' IDENTIFIED BY '$observerSecret'; GRANT SELECT ON performance_schema.data_lock_waits TO 'registration_write_observer'@'127.0.0.1'; GRANT SELECT ON performance_schema.data_locks TO 'registration_write_observer'@'127.0.0.1'; GRANT SELECT ON performance_schema.threads TO 'registration_write_observer'@'127.0.0.1';")
  $env:REGISTRATION_WRITE_OBSERVER_USER = 'registration_write_observer'
  $env:REGISTRATION_WRITE_OBSERVER_PASSWORD = $observerSecret
  $env:REGISTRATION_WRITE_MYSQL_TEST = 'true'
  $env:REGISTRATION_WRITE_TEST_URL = "jdbc:mysql://127.0.0.1:$Port/${database}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true&connectTimeout=5000&socketTimeout=10000"
  $env:REGISTRATION_WRITE_TEST_USER = 'registration_write_test'
  $env:REGISTRATION_WRITE_TEST_PASSWORD = $testSecret
  $settings = Join-Path $repoRoot 'tools/maven-central-settings.xml'
  $mavenArgs = @('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings,'-Dtest=RegistrationWriteMySqlTest')
  if($MavenRepository) { $mavenArgs += "-Dmaven.repo.local=$MavenRepository" }
  if($Offline) { $mavenArgs += '-o' }
  $mavenArgs += 'test'
  $verificationFiles = @('backend/src/test/java/cn/edu/club/registration/RegistrationWriteMySqlTest.java','scripts/Test-RegistrationReapplyFirstRegression.ps1','backend/src/main/java/cn/edu/club/registration/application/RegistrationWriteService.java','backend/src/main/java/cn/edu/club/registration/persistence/JdbcRegistrationRepository.java','backend/src/main/java/cn/edu/club/registration/domain/RegistrationFacts.java','backend/src/main/java/cn/edu/club/registration/domain/RegistrationDecisionPolicy.java','backend/src/main/java/cn/edu/club/event/JdbcEventRegistrationAccess.java','backend/src/main/java/cn/edu/club/time/BusinessTime.java')
  $verificationFiles += @('backend/src/main/java/cn/edu/club/registration/domain/RegistrationDecision.java','backend/src/main/java/cn/edu/club/event/EventRegistrationAccess.java','backend/src/main/java/cn/edu/club/event/LockedEvent.java','backend/src/main/java/cn/edu/club/event/EventLifecycle.java','backend/src/main/java/cn/edu/club/event/EventRegistrationStateException.java','backend/pom.xml','scripts/Local-Dev.Common.ps1','tools/maven-central-settings.xml')
  $verificationFiles += @('backend/src/main/java/cn/edu/club/club/ClubService.java','backend/src/main/java/cn/edu/club/club/ClubRepository.java','backend/src/main/java/cn/edu/club/club/ClubFailure.java')
  $verificationFiles += @(Get-ChildItem (Join-Path $repoRoot 'backend/src/main/resources/db/migration') -Filter 'V*.sql' | ForEach-Object { 'backend/src/main/resources/db/migration/'+$_.Name })
  $verificationSources = @($verificationFiles | ForEach-Object {
    [pscustomobject]@{file=$_; sha256=(Get-FileHash -LiteralPath (Join-Path $repoRoot $_) -Algorithm SHA256).Hash}
  })
  $report = Join-Path $repoRoot 'backend/target/surefire-reports/TEST-cn.edu.club.registration.RegistrationWriteMySqlTest.xml'
  # 只移除该测试生成的旧报告，不能把旧报告冒充本次执行。
  if(Test-Path -LiteralPath $report) { Remove-Item -LiteralPath $report }
  Push-Location (Join-Path $repoRoot 'backend')
  try {
    & mvn.cmd @mavenArgs 2>&1 | Tee-Object -FilePath (Join-Path $runRoot 'maven.log')
    if($LASTEXITCODE -ne 0) { throw '报名原子写入测试失败，本轮原始日志保留在隔离目录。' }
  } finally { Pop-Location }
  if(-not (Test-Path -LiteralPath $report)) { throw '未生成本次测试报告。' }
  [xml]$xml = Get-Content -LiteralPath $report -Raw
  $suite = $xml.testsuite
  if($suite.name -ne 'cn.edu.club.registration.RegistrationWriteMySqlTest' -or
     [int]$suite.tests -ne 49 -or [int]$suite.skipped -ne 0 -or
     [int]$suite.errors -ne 0 -or [int]$suite.failures -ne 0) { throw '测试未完整通过，不生成成功摘要。' }
  $hashes = @(Get-ChildItem (Join-Path $repoRoot 'backend/src/main/resources/db/migration') -Filter 'V*.sql' |
    Sort-Object Name | ForEach-Object { [pscustomobject]@{file=$_.Name; sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash} })
  foreach($source in $verificationSources) {
    if((Get-FileHash -LiteralPath (Join-Path $repoRoot $source.file) -Algorithm SHA256).Hash -ne $source.sha256) {
      throw '验证过程中源码发生变化，拒绝生成成功证据。'
    }
  }
  $summary = [pscustomobject]@{
    date=(Get-Date -Format o); scope='首次报名接入真实ClubService、停用并发及同requestId重试；本地隔离验证，非CI或完整故事/NFR验收'
    baseline=(git -C $repoRoot rev-parse HEAD); mysqlVersion=$version.Out.Trim(); database=$database
    freshIsolatedInstance=$true; existingDevelopmentDatabaseTouched=$false
    suite=$suite.name; tests=[int]$suite.tests; failures=[int]$suite.failures; errors=[int]$suite.errors; skipped=[int]$suite.skipped
    migrations=$hashes; verificationSources=$verificationSources
  }
  $summary | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $runRoot 'summary.json') -Encoding utf8
  # 只导出无秘密的原始Maven日志和结构化结果，不导出数据目录/密码/系统属性XML。
  $log = Get-Content -LiteralPath (Join-Path $runRoot 'maven.log') -Raw
  if($log.Contains($rootSecret) -or $log.Contains($testSecret) -or $log.Contains($observerSecret)) { throw '日志包含临时秘密，拒绝导出。' }
  $testsPassed = $true
} finally {
  try {
    if($server -and -not $server.HasExited) {
      try {
        if(-not $ownsConnectedServer) { throw '未确认连接归属，仅清理本次进程。' }
        $stop = Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqladmin.exe') -Arguments @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$Port",'--user=root','shutdown') -Password $rootSecret
        if($stop.ExitCode -ne 0 -or -not $server.WaitForExit(30000)) { throw '正常停止失败。' }
      } catch {
        if(-not $server.HasExited) { $server.Kill(); if(-not $server.WaitForExit(10000)) { throw '本次实例未退出。' } }
        Write-Warning '已仅停止本脚本启动的实例；隔离目录保留。'
      }
    }
  } finally {
    foreach($key in $envNames) {
      # PowerShell把普通$null传给.NET string参数时可能变成空字符串；显式保留原本不存在的变量。
      $restore = if($null -eq $previous[$key]) { [NullString]::Value } else { $previous[$key] }
      [Environment]::SetEnvironmentVariable($key,$restore,'Process')
    }
    $rootSecret=$null; $testSecret=$null; $nextRootSecret=$null; $observerSecret=$null
  }
}
if($testsPassed) {
  # 成功摘要须在finally结束后补记清理结果，避免只凭测试通过声称实例已停止。
  if(-not $server.HasExited) { throw '本次实例未停止，不能确认清理完成。' }
  $environmentRestored = $true
  foreach($key in $envNames) {
    if([Environment]::GetEnvironmentVariable($key,'Process') -cne $previous[$key]) { $environmentRestored=$false }
  }
  if(-not $environmentRestored) { throw '测试环境变量未完整恢复。' }
  $summary | Add-Member -NotePropertyName isolatedInstanceStopped -NotePropertyValue $true
  $summary | Add-Member -NotePropertyName environmentRestored -NotePropertyValue $true
  $summary | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $runRoot 'summary.json') -Encoding utf8
  $summary | Add-Member -NotePropertyName cleanupChecksPassed -NotePropertyValue $true
  $summary | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $runRoot 'summary.json') -Encoding utf8
  # 所有测试和清理检查通过后才发布；发布失败则还原上一份正式证据。
  $evidence = Join-Path $repoRoot 'docs/verification/C-registration-reapply-first-regression'
  $backup = Join-Path $runRoot 'previous-evidence'
  [void](New-Item -ItemType Directory -Path $backup)
  $files = @('maven-output.txt','summary.json')
  $existed = @{}
  foreach($name in $files) {
    $target = Join-Path $evidence $name
    $existed[$name] = Test-Path -LiteralPath $target
    if($existed[$name]) { Copy-Item -LiteralPath $target -Destination (Join-Path $backup $name) }
  }
  [void](New-Item -ItemType Directory -Path $evidence -Force)
  try {
    Copy-Item -LiteralPath (Join-Path $runRoot 'maven.log') -Destination (Join-Path $evidence 'maven-output.txt')
    Copy-Item -LiteralPath (Join-Path $runRoot 'summary.json') -Destination (Join-Path $evidence 'summary.json')
  } catch {
    foreach($name in $files) {
      $target = Join-Path $evidence $name
      if($existed[$name]) { Copy-Item -LiteralPath (Join-Path $backup $name) -Destination $target }
      elseif(Test-Path -LiteralPath $target) { Remove-Item -LiteralPath $target }
    }
    throw
  }
  Write-Host "报名原子写入验证及清理完成，已发布证据；隔离原始记录：$runRoot"
}
} catch {
  # 不记录可能含凭据的异常正文；原始测试/服务端诊断留在本次隔离目录。
  [pscustomobject]@{date=(Get-Date -Format o); succeeded=$false; testsPassed=$testsPassed;
    stage='测试、清理检查或证据发布失败'; diagnosticDirectory=$runRoot} |
    ConvertTo-Json | Set-Content -LiteralPath (Join-Path $runRoot 'failure.json') -Encoding utf8
  throw "报名原子写入验证未完成，诊断保留于 $runRoot；不发布本次成功证据。"
}
