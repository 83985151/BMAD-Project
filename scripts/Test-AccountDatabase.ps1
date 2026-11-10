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
$database = "b_login_db_$suffix"
$runRoot = Join-Path $repoRoot ".local/account-database-tests/$suffix"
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
$rootSecret = ''
$testSecret = $null
$envNames = @('ACCOUNT_DATABASE_MYSQL_TEST','ACCOUNT_DATABASE_TEST_URL','ACCOUNT_DATABASE_TEST_USER','ACCOUNT_DATABASE_TEST_PASSWORD','MYSQL_PWD','DB_URL','DB_USERNAME','DB_PASSWORD')
$previous = @{}
foreach($key in $envNames) { $previous[$key] = [Environment]::GetEnvironmentVariable($key,'Process') }
try {
  # 空密码初始化不能继承用户已有的 MySQL CLI 密码；关闭本次实例后再恢复。
  $env:MYSQL_PWD = $null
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
  $nextRootSecret = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' '' "ALTER USER 'root'@'localhost' IDENTIFIED BY '$nextRootSecret';")
  $rootSecret = $nextRootSecret
  $nextRootSecret = $null
  $testSecret = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' $rootSecret "CREATE DATABASE $database; CREATE USER 'account_database_test'@'127.0.0.1' IDENTIFIED BY '$testSecret'; GRANT ALL PRIVILEGES ON $database.* TO 'account_database_test'@'127.0.0.1';")
  $env:ACCOUNT_DATABASE_MYSQL_TEST = 'true'
  $env:ACCOUNT_DATABASE_TEST_URL = "jdbc:mysql://127.0.0.1:$Port/${database}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true"
  $env:ACCOUNT_DATABASE_TEST_USER = 'account_database_test'
  $env:ACCOUNT_DATABASE_TEST_PASSWORD = $testSecret
  $settings = Join-Path $repoRoot 'tools/maven-central-settings.xml'
  $mavenArgs = @('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings)
  if($MavenRepository) { $mavenArgs += "-Dmaven.repo.local=$MavenRepository" }
  if($Offline) { $mavenArgs += '-o' }
  $mavenArgs += @('clean','package')
  # 只清理本次三套测试的生成报告，防止 skipTests 等外部参数使旧报告冒充本次结果。
  $expectedSuites = @{
    'cn.edu.club.account.AccountDatabaseMySqlTest' = 10
    'cn.edu.club.system.SystemControllerTest' = 3
  }
  $reportsRoot = Join-Path $repoRoot 'backend/target/surefire-reports'
  foreach($suite in $expectedSuites.Keys) {
    $reportFile = Join-Path $reportsRoot "TEST-$suite.xml"
    if(Test-Path -LiteralPath $reportFile) { Remove-Item -LiteralPath $reportFile }
  }
  Push-Location (Join-Path $repoRoot 'backend')
  try {
    & mvn.cmd @mavenArgs 2>&1 | Tee-Object -FilePath (Join-Path $runRoot 'maven.log')
    if($LASTEXITCODE -ne 0) { throw '账号数据库测试失败，检查本次隔离日志。' }
  } finally { Pop-Location }
  $summaries = @(Get-ChildItem -LiteralPath (Join-Path $repoRoot 'backend/target/surefire-reports') -Filter 'TEST-*.xml' | ForEach-Object {
    [xml]$report = Get-Content -LiteralPath $_.FullName -Raw
    [pscustomobject]@{ suite=$report.testsuite.name; tests=[int]$report.testsuite.tests; failures=[int]$report.testsuite.failures; errors=[int]$report.testsuite.errors; skipped=[int]$report.testsuite.skipped }
  })
  foreach($suite in $expectedSuites.Keys) {
    $actual = @($summaries | Where-Object suite -eq $suite)
    if($actual.Count -ne 1 -or $actual[0].tests -ne $expectedSuites[$suite] -or
       $actual[0].skipped -ne 0 -or $actual[0].failures -ne 0 -or $actual[0].errors -ne 0) {
      throw "本次测试未完整执行：$suite"
    }
  }
  # 在本次专用库中调用真实打包CLI和PowerShell凭据流程，避免只测Java内部方法。
  [void](Invoke-LocalSql $runtime 'account_database_test' $testSecret "USE $database; DELETE FROM app_user;")
  $env:DB_URL=$env:ACCOUNT_DATABASE_TEST_URL
  $env:DB_USERNAME=$env:ACCOUNT_DATABASE_TEST_USER
  $env:DB_PASSWORD=$env:ACCOUNT_DATABASE_TEST_PASSWORD
  & (Join-Path $PSScriptRoot 'Initialize-DevAccounts.ps1') -GeneratePasswords -CredentialSet "login-$suffix" -SkipBuild
  $before=Invoke-LocalSql $runtime 'account_database_test' $testSecret "USE $database; SELECT user_id,password_hash,role_code,account_status,created_at,updated_at FROM app_user ORDER BY user_id;"
  & (Join-Path $PSScriptRoot 'Initialize-DevAccounts.ps1') -GeneratePasswords -CredentialSet "login-$suffix" -SkipBuild
  $after=Invoke-LocalSql $runtime 'account_database_test' $testSecret "USE $database; SELECT user_id,password_hash,role_code,account_status,created_at,updated_at FROM app_user ORDER BY user_id;"
  if($before -ne $after){throw '重复初始化改变了已有账号'}
  if((Invoke-LocalSql $runtime 'account_database_test' $testSecret "USE $database; SELECT COUNT(*) FROM app_user;") -ne '3'){throw '未准备完整三类账号'}
  $before=$null; $after=$null
  $credentialLockPath=Join-Path $repoRoot ".local/credentials/dev-accounts/login-$suffix/.initialize.lock"
  $heldCredentialLock=[System.IO.File]::Open($credentialLockPath,[System.IO.FileMode]::OpenOrCreate,[System.IO.FileAccess]::ReadWrite,[System.IO.FileShare]::None)
  try {
    $blocked=$false
    try { & (Join-Path $PSScriptRoot 'Initialize-DevAccounts.ps1') -GeneratePasswords -CredentialSet "login-$suffix" -SkipBuild }
    catch { if($_.Exception.Message -like '此凭据组正在初始化*'){$blocked=$true}else{throw} }
    if(-not $blocked){throw '未拒绝并发凭据组初始化'}
  } finally {$heldCredentialLock.Dispose()}
  [pscustomobject]@{ date=(Get-Date -Format o); scope='V2用户角色迁移和开发账号初始化，非真实登录或NFR验收'; mysqlVersion=$version.Out.Trim(); suites=$summaries; packagedInitializer='passed'; credentialScriptIdempotency='passed'; credentialGroupConcurrencyGuard='passed'; productionMigrationExecuted=$false } |
    ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $runRoot 'summary.json') -Encoding utf8
  Write-Host "验证完成，隔离证据：$runRoot"
} finally {
  try {
    if($server -and -not $server.HasExited) {
      $stop = Invoke-PrivateNative -Executable (Join-Path $MySqlHome 'bin/mysqladmin.exe') -Arguments @('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$Port",'--user=root','shutdown') -Password $rootSecret
      if($stop.ExitCode -ne 0 -or -not $server.WaitForExit(30000)) { throw '隔离实例未正常退出，需检查本次进程。' }
    }
  } finally {
    foreach($key in $envNames) { [Environment]::SetEnvironmentVariable($key,$previous[$key],'Process') }
    $rootSecret=$null; $testSecret=$null
  }
}
