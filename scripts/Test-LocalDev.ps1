param([switch]$ExerciseDatabaseOutage)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$paths=Get-LocalDevPaths
$runtime=Get-Content -LiteralPath (Join-Path $paths.Db 'runtime.json') -Raw | ConvertFrom-Json
$checks=[System.Collections.Generic.List[object]]::new()
function Record-Check([string]$Name,[bool]$Passed,[object]$Observed) {
  $checks.Add([pscustomobject]@{name=$Name;passed=$Passed;observed=$Observed})
  if(-not $Passed){throw "Verification failed: $Name"}
  Write-Host "PASS: $Name"
}
function Get-LocalHttp([string]$Uri){Invoke-WebRequest $Uri -TimeoutSec 12 -SkipHttpErrorCheck}
$appPassword=Get-PlainCredential $runtime.AppCredential
$server=Invoke-LocalSql $runtime 'club_dev' $appPassword 'SELECT VERSION(), @@port, @@bind_address;'
Record-Check 'real-mysql-version-and-loopback-binding' ($server -match '^8[.]4[.]' -and $server.Contains('3307') -and $server.Contains('127.0.0.1')) $server
$migrationBefore=Invoke-LocalSql $runtime 'club_dev' $appPassword "USE club_events; SELECT COUNT(*) FROM flyway_schema_history WHERE version='1' AND success=1;"
Record-Check 'flyway-v1-success-record' ($migrationBefore -eq '1') $migrationBefore
$tables=Invoke-LocalSql $runtime 'club_dev' $appPassword "SELECT TABLE_NAME FROM information_schema.TABLES WHERE TABLE_SCHEMA='club_events' ORDER BY TABLE_NAME;"
Record-Check 'database-reachable-with-project-account' ($tables.Contains('flyway_schema_history')) $tables
$args=@('--no-defaults','--protocol=TCP','--host=127.0.0.1',"--port=$($runtime.Port)",'--user=club_dev','--batch','--skip-column-names')
$restricted=Invoke-PrivateNative -Executable (Join-Path $runtime.Home 'bin/mysql.exe') -Arguments $args -InputText 'SELECT COUNT(*) FROM mysql.user;' -Password $appPassword
Record-Check 'project-account-cannot-read-system-account-table' ($restricted.ExitCode -ne 0) 'access denied as expected; diagnostics omitted'
$api=Get-LocalHttp 'http://127.0.0.1:8080/api/system/health'
Record-Check 'backend-database-health' ($api.StatusCode -eq 200 -and ($api.Content|ConvertFrom-Json).status -eq 'UP') ([int]$api.StatusCode)
$page=Get-LocalHttp 'http://127.0.0.1:5173/'
Record-Check 'frontend-document-served' ($page.StatusCode -eq 200 -and $page.Content.Contains('id="app"')) ([int]$page.StatusCode)
$proxy=Get-LocalHttp 'http://127.0.0.1:5173/api/system/health'
Record-Check 'frontend-proxy-to-real-backend-and-mysql' ($proxy.StatusCode -eq 200 -and ($proxy.Content|ConvertFrom-Json).status -eq 'UP') ([int]$proxy.StatusCode)
$unauthorized=Get-LocalHttp 'http://127.0.0.1:5173/api/activities'
Record-Check 'business-endpoint-rejects-unauthenticated-through-proxy' ($unauthorized.StatusCode -eq 401 -and ($unauthorized.Content|ConvertFrom-Json).code -eq 'AUTH_REQUIRED') ([int]$unauthorized.StatusCode)
if($ExerciseDatabaseOutage){
  $serverId=[int](Get-Content -LiteralPath $runtime.PidFile -Raw).Trim()
  if(-not (Assert-ProjectProcess $serverId $runtime.Config)){throw 'Project server ownership could not be verified.'}
  try{
    [void](Invoke-LocalSql $runtime 'root' (Get-PlainCredential $runtime.RootCredential) 'SHUTDOWN;')
    Wait-ProjectProcessExit $serverId $runtime.Config
    for($i=0;$i -lt 40 -and (Test-LocalPort $runtime.Port);$i++){Start-Sleep -Milliseconds 250}
    $down=Get-LocalHttp 'http://127.0.0.1:5173/api/system/health'
    Record-Check 'actual-database-outage-produces-503-not-fake-up' ($down.StatusCode -eq 503 -and ($down.Content|ConvertFrom-Json).status -eq 'DOWN') ([int]$down.StatusCode)
  } finally {
    & (Join-Path $PSScriptRoot 'Initialize-LocalMySql.ps1')
  }
  $recovered=$false
  for($i=0;$i -lt 30;$i++){
    $after=Get-LocalHttp 'http://127.0.0.1:5173/api/system/health'
    if($after.StatusCode -eq 200 -and ($after.Content|ConvertFrom-Json).status -eq 'UP'){$recovered=$true;break}
    Start-Sleep -Milliseconds 300
  }
  Record-Check 'database-restart-recovers-health' $recovered ([int]$after.StatusCode)
  $migrationAfter=Invoke-LocalSql $runtime 'club_dev' $appPassword "USE club_events; SELECT COUNT(*) FROM flyway_schema_history WHERE version='1' AND success=1;"
  Record-Check 'database-restart-preserves-single-v1-record' ($migrationAfter -eq '1' -and $migrationBefore -eq $migrationAfter) $migrationAfter
}
$appPassword=$null
$report=[pscustomobject]@{date=(Get-Date -Format 'yyyy-MM-ddTHH:mm:ssK');scope='real MySQL, Flyway, HTTP and frontend development proxy; not business stories or NFR';mysqlPort=$runtime.Port;databaseOutageExercised=[bool]$ExerciseDatabaseOutage;checks=$checks}
$evidence=Join-Path $paths.Repo 'docs/verification/local-runtime-checks.json'
$report|ConvertTo-Json -Depth 6|Set-Content -LiteralPath $evidence -Encoding utf8
Write-Host "Saved sanitized verification evidence: $evidence"
