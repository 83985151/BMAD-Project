param(
  [string]$Maven = 'C:\Users\lenovo\Documents\Codex\apache-maven-3.9.9\bin\mvn.cmd',
  [switch]$SimulateFailureAfterEnvironmentMutation
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$runtimePath = Join-Path $repo '.local/mysql/runtime.json'
if (-not (Test-Path -LiteralPath $runtimePath)) {
  throw 'Project MySQL is not initialized. Run scripts/Initialize-LocalMySql.ps1 first.'
}
if (-not (Test-Path -LiteralPath $Maven)) {
  $Maven = (Get-Command mvn.cmd -ErrorAction Stop).Source
}

$runtime = Get-Content -LiteralPath $runtimePath -Raw | ConvertFrom-Json
$credential = Import-Clixml -LiteralPath $runtime.RootCredential
$password = $credential.GetNetworkCredential().Password
$mysql = Join-Path $runtime.Home 'bin/mysql.exe'
$database = 'a_student_event_' + ([guid]::NewGuid().ToString('N').Substring(0, 12))
$settings = Join-Path $repo 'tools/maven-central-settings.xml'
$report = Join-Path $repo 'backend/target/surefire-reports/TEST-cn.edu.club.event.StudentEventQueryMySqlTest.xml'
$resultDir = Join-Path $repo '.local/verification'
[void](New-Item -ItemType Directory -Force -Path $resultDir)

$environmentNames = @(
  'STUDENT_EVENT_MYSQL_TEST',
  'STUDENT_EVENT_TEST_URL',
  'STUDENT_EVENT_TEST_USER',
  'STUDENT_EVENT_TEST_PASSWORD',
  'MYSQL_PWD'
)
$previousEnvironment = @{}
foreach ($name in $environmentNames) {
  $previousEnvironment[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}
$failure = $null
try {
  $env:MYSQL_PWD = $password
  & $mysql -h 127.0.0.1 -P $runtime.Port -u $credential.UserName -e "CREATE DATABASE ``$database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci"
  if ($LASTEXITCODE -ne 0) { throw 'Failed to create isolated database.' }

  $env:STUDENT_EVENT_MYSQL_TEST = 'true'
  $env:STUDENT_EVENT_TEST_URL = "jdbc:mysql://127.0.0.1:$($runtime.Port)/${database}?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true&useSSL=false&allowPublicKeyRetrieval=true"
  $env:STUDENT_EVENT_TEST_USER = $credential.UserName
  $env:STUDENT_EVENT_TEST_PASSWORD = $password
  if ($SimulateFailureAfterEnvironmentMutation) {
    throw [InvalidOperationException]::new('controlled-environment-restore-failure')
  }

  Push-Location (Join-Path $repo 'backend')
  try {
    & $Maven -gs $settings -s $settings '-Dtest=StudentEventQueryMySqlTest' test
    if ($LASTEXITCODE -ne 0) { throw "Maven test failed with exit code $LASTEXITCODE." }
  } finally {
    Pop-Location
  }

  [xml]$xml = Get-Content -LiteralPath $report -Raw
  $mysqlVersion = (& $mysql -h 127.0.0.1 -P $runtime.Port -u $credential.UserName -N -s -e 'SELECT VERSION()').Trim()
  if ($LASTEXITCODE -ne 0) { throw 'Failed to read MySQL version.' }
  $summary = [ordered]@{
    executedAt = (Get-Date).ToUniversalTime().ToString('yyyy-MM-ddTHH:mm:ss.fffZ')
    mysqlVersion = $mysqlVersion
    databasePattern = 'a_student_event_<random-12-hex>'
    tests = [int]$xml.testsuite.tests
    failures = [int]$xml.testsuite.failures
    errors = [int]$xml.testsuite.errors
    skipped = [int]$xml.testsuite.skipped
  }
  $summary | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $resultDir 'story-2-5-mysql.json') -Encoding utf8
  $summary | Format-List
} catch {
  $failure = $_
} finally {
  try {
    & $mysql -h 127.0.0.1 -P $runtime.Port -u $credential.UserName -e "DROP DATABASE IF EXISTS ``$database``"
    if ($LASTEXITCODE -ne 0 -and $null -eq $failure) {
      $failure = [Management.Automation.ErrorRecord]::new(
        [InvalidOperationException]::new('Failed to drop isolated database.'),
        'StudentEventDatabaseCleanupFailed',
        [Management.Automation.ErrorCategory]::OperationStopped,
        $database
      )
    }
  } catch {
    if ($null -eq $failure) { $failure = $_ }
  } finally {
    Restore-ProcessEnvironmentSnapshot -Snapshot $previousEnvironment
  }
}
if ($null -ne $failure) { throw $failure }
