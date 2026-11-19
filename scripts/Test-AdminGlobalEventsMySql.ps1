param([string]$Maven)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$runtimePath = Join-Path $repo '.local/mysql/runtime.json'
if (-not (Test-Path -LiteralPath $runtimePath)) { throw 'Project MySQL is not initialized. Run scripts/Initialize-LocalMySql.ps1 first.' }
if (-not $Maven) {
  $bundledMaven = Join-Path $env:USERPROFILE 'Documents/Codex/apache-maven-3.9.9/bin/mvn.cmd'
  $Maven = if (Test-Path -LiteralPath $bundledMaven) { $bundledMaven } else { (Get-Command mvn.cmd -ErrorAction Stop).Source }
}
if (-not (Test-Path -LiteralPath $Maven)) { throw 'Maven executable not found.' }

$runtime = Get-Content -LiteralPath $runtimePath -Raw | ConvertFrom-Json
$credential = Import-Clixml -LiteralPath $runtime.RootCredential
$password = $credential.GetNetworkCredential().Password
$mysql = Join-Path $runtime.Home 'bin/mysql.exe'
$database = 'a_admin_global_event_' + ([guid]::NewGuid().ToString('N').Substring(0, 12))
$settings = Join-Path $repo 'tools/maven-central-settings.xml'
$report = Join-Path $repo 'backend/target/surefire-reports/TEST-cn.edu.club.event.AdminGlobalEventMySqlTest.xml'
$resultDir = Join-Path $repo '.local/verification'
[void](New-Item -ItemType Directory -Force -Path $resultDir)

$environmentNames = @('ADMIN_GLOBAL_EVENT_MYSQL_TEST','ADMIN_GLOBAL_EVENT_TEST_URL','ADMIN_GLOBAL_EVENT_TEST_USER','ADMIN_GLOBAL_EVENT_TEST_PASSWORD','MYSQL_PWD')
$previousEnvironment = @{}
foreach ($name in $environmentNames) { $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
$failure = $null
$databaseCreated = $false
try {
  $env:MYSQL_PWD = $password
  & $mysql -h 127.0.0.1 -P $runtime.Port -u $credential.UserName -e "CREATE DATABASE ``$database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
  if ($LASTEXITCODE -ne 0) { throw 'Failed to create isolated database.' }
  $databaseCreated = $true

  $env:ADMIN_GLOBAL_EVENT_MYSQL_TEST = 'true'
  $env:ADMIN_GLOBAL_EVENT_TEST_URL = "jdbc:mysql://127.0.0.1:$($runtime.Port)/${database}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true"
  $env:ADMIN_GLOBAL_EVENT_TEST_USER = $credential.UserName
  $env:ADMIN_GLOBAL_EVENT_TEST_PASSWORD = $password
  Push-Location (Join-Path $repo 'backend')
  try {
    & $Maven -gs $settings -s $settings --no-transfer-progress '-Dtest=AdminGlobalEventMySqlTest' test
    if ($LASTEXITCODE -ne 0) { throw "Maven test failed with exit code $LASTEXITCODE." }
  } finally { Pop-Location }

  [xml]$xml = Get-Content -LiteralPath $report -Raw
  $mysqlVersion = (& $mysql -h 127.0.0.1 -P $runtime.Port -u $credential.UserName -N -s -e 'SELECT VERSION()').Trim()
  if ($LASTEXITCODE -ne 0) { throw 'Failed to read MySQL version.' }
  $summary = [ordered]@{ executedAt=(Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ss.fffZ'); mysqlVersion=$mysqlVersion; databasePattern='a_admin_global_event_<random-12-hex>'; tests=[int]$xml.testsuite.tests; failures=[int]$xml.testsuite.failures; errors=[int]$xml.testsuite.errors; skipped=[int]$xml.testsuite.skipped }
  $summary | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $resultDir 'story-4-1-mysql.json') -Encoding utf8
  $summary | Format-List
} catch { $failure = $_ }
finally {
  try { if ($databaseCreated) {
    & $mysql -h 127.0.0.1 -P $runtime.Port -u $credential.UserName -e "DROP DATABASE IF EXISTS ``$database``"
    if ($LASTEXITCODE -ne 0 -and $null -eq $failure) { $failure = [InvalidOperationException]::new('Failed to drop isolated database.') }
  } } catch { if ($null -eq $failure) { $failure = $_ } }
  finally { Restore-ProcessEnvironmentSnapshot -Snapshot $previousEnvironment }
}
if ($null -ne $failure) { throw $failure }
