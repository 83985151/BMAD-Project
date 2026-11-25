#requires -Version 7.5
param(
  [Parameter(Mandatory)][string]$MySqlHome,
  [int]$Port = 0,
  [string]$MavenRepository,
  [switch]$Offline,
  [switch]$Story41EvidenceOnly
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
$runRoot = Join-Path $repoRoot ".local/event-cancellation-closeout/$suffix"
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
$envNames = @('STORY28_CLOSEOUT_MYSQL_TEST','C_CANCELLATION_MYSQL_TEST','EVENT_CREATION_MYSQL_TEST','CLUB_MANAGEMENT_MYSQL_TEST','CLUB_MANAGEMENT_TEST_URL','CLUB_MANAGEMENT_TEST_USER','CLUB_MANAGEMENT_TEST_PASSWORD','CLUB_MANAGEMENT_OBSERVER_USER','CLUB_MANAGEMENT_OBSERVER_PASSWORD','ACCOUNT_DATABASE_MYSQL_TEST','EVENT_LOCK_MYSQL_TEST','REGISTRATION_STORAGE_MYSQL_TEST','MYSQL_PWD','MAVEN_OPTS','STORY28_CLOSEOUT_EVIDENCE_DIR','STORY28_CLOSEOUT_SOURCE_REVISION')
$previous = @{}
foreach($key in $envNames) { $previous[$key] = [Environment]::GetEnvironmentVariable($key,'Process') }
try {
  # 空密码初始化不能继承用户已有的 MySQL CLI 密码；关闭本次实例后再恢复。
  $env:MYSQL_PWD = $null
  # Maven 与测试 JVM 均明确使用UTF-8，避免本机默认代码页损坏控制台证据。
  $env:MAVEN_OPTS = ($previous['MAVEN_OPTS'] + ' -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8').Trim()
  $structured = Join-Path $runRoot 'structured'
  [void](New-Item -ItemType Directory -Path $structured)
  $env:STORY28_CLOSEOUT_EVIDENCE_DIR = $structured
  $env:STORY28_CLOSEOUT_SOURCE_REVISION = (git -C $repoRoot rev-parse HEAD).Trim()
  function VerificationSources {
    $paths = @((Get-ChildItem (Join-Path $repoRoot 'backend/src') -Recurse -File).FullName)
    $paths += @('backend/pom.xml','scripts/Test-EventCancellationCloseout.ps1','scripts/Local-Dev.Common.ps1','tools/maven-central-settings.xml') | ForEach-Object {Join-Path $repoRoot $_}
    @($paths | Sort-Object -Unique | ForEach-Object {[pscustomobject]@{file=[IO.Path]::GetRelativePath($repoRoot,$_).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash}})
  }
  $sourceBefore = @(VerificationSources)
  # 每轮构建使用全新源码副本，既有 target 的旧 class/资源不能进入本次 JVM。
  $buildRoot = Join-Path $runRoot 'build/backend'
  if(Test-Path -LiteralPath $buildRoot){throw '本次构建目录必须全新'}
  [void](New-Item -ItemType Directory -Path $buildRoot)
  Copy-Item -LiteralPath (Join-Path $repoRoot 'backend/src') -Destination (Join-Path $buildRoot 'src') -Recurse
  Copy-Item -LiteralPath (Join-Path $repoRoot 'backend/pom.xml') -Destination (Join-Path $buildRoot 'pom.xml')
  foreach($item in $sourceBefore | Where-Object {$_.file.StartsWith('backend/')}){
    $copied = Join-Path $buildRoot $item.file.Substring('backend/'.Length)
    if((Get-FileHash -LiteralPath $copied -Algorithm SHA256).Hash -cne $item.sha256){throw '构建副本与输入清单不同'}
  }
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
    # Windows受限环境中的TCP探针可能误报；先等本次实例自己的日志确认就绪，随后立即以SQL核对datadir归属。
    if((Test-Path -LiteralPath (Join-Path $runRoot 'mysql.log')) -and
       (Select-String -LiteralPath (Join-Path $runRoot 'mysql.log') -SimpleMatch 'ready for connections' -Quiet)) { $ready=$true; break }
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
  $env:C_CANCELLATION_MYSQL_TEST = $null
  $env:STORY28_CLOSEOUT_MYSQL_TEST = 'true'
  $env:CLUB_MANAGEMENT_TEST_URL = "jdbc:mysql://127.0.0.1:$Port/${database}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true"
  $env:CLUB_MANAGEMENT_TEST_USER = 'club_management_test'
  $env:CLUB_MANAGEMENT_TEST_PASSWORD = $testSecret
  $settings = Join-Path $repoRoot 'tools/maven-central-settings.xml'
  $mavenArgs = @('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings)
  if($MavenRepository) { $mavenArgs += "-Dmaven.repo.local=$MavenRepository" }
  if($Offline) { $mavenArgs += '-o' }
  # 本机 JDK17 的 AF_UNIX 管道 connect 报 EINVAL；为本次 JVM 指定不存在的 socket 目录，
  # 使 JDK PipeImpl 使用其内置 TCP 回环回退。不修改机器配置或生产 JVM。
  $unavailableSockets = Join-Path $runRoot 'unix-sockets-unavailable'
  if(Test-Path -LiteralPath $unavailableSockets){throw '测试专用 socket 回退路径应不存在'}
  $testSelector = if($Story41EvidenceOnly){'EventCancellationCloseoutMySqlTest#story41Ac5Ac7ReadOnlyChain'}else{'EventCancellationCloseoutMySqlTest'}
  $mavenArgs += @(('-Dtest='+$testSelector),('-DargLine=-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 -Djava.net.preferIPv4Stack=true -Djdk.net.unixdomain.tmpdir='+$unavailableSockets+' -Dstory28.closeout.run='+$runRoot),'test')
  # 只清理本次必查测试的生成报告，防止 skipTests 等外部参数使旧报告冒充本次结果。
  $expectedSuites = @{ 'cn.edu.club.event.EventCancellationCloseoutMySqlTest' = $(if($Story41EvidenceOnly){1}else{15}) }
  $reportsRoot = Join-Path $buildRoot 'target/surefire-reports'
  if(Test-Path -LiteralPath $reportsRoot) {
    foreach($suite in $expectedSuites.Keys) {
      $reportFile = Join-Path $reportsRoot "TEST-$suite.xml"
      if(Test-Path -LiteralPath $reportFile) { Remove-Item -LiteralPath $reportFile }
    }
  }
  Push-Location $buildRoot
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
  $scope=if($Story41EvidenceOnly){'Story4.1 AC5/AC7最小补证：真实管理员下架后，同批全局列表、详情与已提交数据库状态对照，并验证两次GET零写入；未运行分页或无关全量回归'}else{'双管理员真实HTTP竞争、独立取消边界、缺适配器及精确事务故障；非完整Story2.8验收'}
  [pscustomobject]@{baseline=(git -C $repoRoot rev-parse HEAD); suites=$summaries; database=$database; scope=$scope} | ConvertTo-Json -Depth 8 | Set-Content (Join-Path $runRoot 'summary.json')
  Write-Host "业务测试结束，待清理和证据校验：$runRoot"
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
$sourceAfter = @(VerificationSources)
if(($sourceBefore|ConvertTo-Json -Compress) -cne ($sourceAfter|ConvertTo-Json -Compress)){throw '测试前后源文件发生变化，不发布成功证据'}
$owned = @(Get-CimInstance Win32_Process -Filter "Name = 'java.exe' OR Name = 'mysqld.exe'" | Where-Object {$_.CommandLine -and $_.CommandLine.Contains($runRoot)})
if($owned.Count){throw '独立进程检查发现本轮Java/MySQL残留，不发布成功证据'}
$caseFiles=@()
$caseIds=if($Story41EvidenceOnly){@('STORY41-AC5-AC7')}else{@('R01','R02','R05','R06','R07A','R07B','S02-CLOSED','S02-EXPIRED','S02-DISABLED-CLUB','S04','F01','F03','F04','F05')}
foreach($id in $caseIds){
  $path=Join-Path $structured "$id.json"
  if(-not(Test-Path -LiteralPath $path)){throw "结构化证据缺失：$id"}
  $raw=[Text.UTF8Encoding]::new($false,$true).GetString([IO.File]::ReadAllBytes($path))
  if($raw.Contains([char]0xFFFD)){throw "证据出现解码替换字符：$id"}
  $case=$raw|ConvertFrom-Json -DateKind String
  # 环境已恢复；只能用运行时记录的基线核对，不能读取恢复后的测试标志。
  $expectedReview=if($Story41EvidenceOnly){'PENDING_B'}else{'PENDING_C'}
  if($case.case -ne $id -or $case.execution -ne 'PASS' -or $case.review -ne $expectedReview -or $case.baseline -ne $summary.baseline){throw "结构化状态/基线不符：$id"}
  $caseFiles += [pscustomobject]@{file="$id.json";sha256=(Get-FileHash $path -Algorithm SHA256).Hash}
}
$summary | Add-Member verificationSources $sourceAfter
$summary | Add-Member sourceUnchangedDuringRun $true
$summary | Add-Member sourceSetReenumeratedAfterRun $true
$summary | Add-Member buildMode '全新源码副本构建，无既有target产物；副本逐文件SHA256与输入清单一致'
$summary | Add-Member hashScope '测试前后逐文件SHA一致；基线加本次测试/脚本工作区增量'
$summary | Add-Member independentOwnedProcessResidue $owned.Count
$summary | Add-Member structuredEvidence $caseFiles
$summary | Add-Member review $(if($Story41EvidenceOnly){'PENDING_B'}else{'PENDING_C'})
$summary | Add-Member wholeStoryStatus 'in-progress'
$summary | ConvertTo-Json -Depth 12 | Set-Content (Join-Path $runRoot 'summary.json') -Encoding utf8
$evidence=Join-Path $repoRoot $(if($Story41EvidenceOnly){'docs/verification/A-story41-ac5-ac7-20261125'}else{'docs/verification/B-story28-closeout'})
[void](New-Item -ItemType Directory -Path $evidence -Force)
Copy-Item (Join-Path $runRoot 'maven.log') (Join-Path $evidence 'maven-output.txt')
Copy-Item (Join-Path $runRoot 'summary.json') (Join-Path $evidence 'summary.json')
foreach($id in $caseIds){Copy-Item (Join-Path $structured "$id.json") (Join-Path $evidence "$id.json")}
if($Story41EvidenceOnly){Write-Host 'Story4.1 AC5/AC7最小补证通过并已发布；等待B复核。'}else{Write-Host '收尾专项十五项测试、清理及UTF-8证据校验通过；尚未正式交C复核。'}
