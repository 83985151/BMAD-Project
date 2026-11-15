#requires -Version 7.5
# 显式环境工具自检：会修改并重置该隔离环境夹具，不用于ID-D1或Q14验收。
param([Parameter(Mandatory)][ValidatePattern('^[a-z0-9-]{1,40}$')][string]$Name)
$ErrorActionPreference='Stop'
$tool=Join-Path $PSScriptRoot 'Story32-Environment.ps1'
$dir=Join-Path (Split-Path $PSScriptRoot -Parent) ".local/story32-environment/$Name"
$stateFile=Join-Path $dir 'runtime.json'
$runtime=Get-Content -Raw $stateFile|ConvertFrom-Json
$results=[Collections.Generic.List[object]]::new()
$completed=$false
$startedByCheck=$false
$keys=@('DB_URL','DB_USERNAME','DB_PASSWORD','MYSQL_PWD','JAVA_HOME','PATH','S32_OWNER_ID','TEMP','TMP')
$previous=@{};foreach($key in $keys){$previous[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
function Check($label,$pass){$results.Add(@{name=$label;passed=[bool]$pass});if(-not $pass){throw "检查失败:$label"};Write-Output "PASS $label"}
function Health{(Invoke-RestMethod "http://127.0.0.1:$($runtime.apiPort)/api/system/health" -TimeoutSec 3).status -eq 'UP'}
function Reject($action){$rejected=$false;try{& $tool -Action $action -Name $Name}catch{$rejected=$true};Check "$action-refused" $rejected}
try{
  & $tool -Action Start -Name $Name
  $startedByCheck=$true
  Check 'real-boot-health' (Health)
  Reject 'Start';Check 'duplicate-start-preserves-running-environment' (Health)
  Reject 'Reset';Check 'live-reset-refusal-preserves-running-environment' (Health)
  & $tool -Action Verify -Name $Name
  Check 'verification-preserves-running-environment' (Health)
  . (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
  $db=@{Home=$runtime.mysqlHome;Port=$runtime.dbPort}
  $rootPassword=Get-PlainCredential (Join-Path $dir 'root.xml')
  [void](Invoke-LocalSql $db 'root' $rootPassword "USE club_events; UPDATE club SET status='DISABLED' WHERE club_id=1; UPDATE club_event SET deadline='2000-01-01' WHERE event_id=1; UPDATE registration_queue SET last_seq=50 WHERE event_id=2;")
  Reject 'Verify';Check 'invalid-fixture-rejection-preserves-running-environment' (Health)
  if ($startedByCheck) { & $tool -Action Stop -Name $Name }
  & $tool -Action Reset -Name $Name
  & $tool -Action Verify -Name $Name
  $backups=@(Get-ChildItem $dir -Filter 'before-reset-*.json' | Where-Object { (Get-Content -Raw $_.FullName) -match '50' })
  Check 'pre-reset-evidence-preserved' ($backups.Count -gt 0)
  $original=[IO.File]::ReadAllText($stateFile)
  try{
    $bad=$original|ConvertFrom-Json;$bad.dbPort=3307
    [IO.File]::WriteAllText($stateFile,($bad|ConvertTo-Json -Depth 8))
    Reject 'Reset'
  }finally{[IO.File]::WriteAllText($stateFile,$original)}
  $rejected=$false;try{& $tool -Action Prepare -Name $Name}catch{$rejected=$true}
  Check 'repeat-prepare-refuses-overwrite' $rejected
  $mismatch=@($keys|Where-Object{[Environment]::GetEnvironmentVariable($_,'Process') -cne $previous[$_]})
  Check 'process-environment-restored' ($mismatch.Count -eq 0)
  $residue=@(Get-CimInstance Win32_Process|Where-Object{$_.Name -in @('java.exe','mysqld.exe') -and $_.CommandLine -and ($_.CommandLine.Contains($runtime.config) -or $_.CommandLine.Contains($runtime.jar))})
  Check 'independent-process-residue-zero' ($residue.Count -eq 0)
  $completed=$true
}finally{
  if ($startedByCheck) { & $tool -Action Stop -Name $Name }
  $record=@{scope='B环境工具自检，非ID-D1功能测试或真实学生计时';completed=$completed;checks=$results;q14='NOT_RUN';at=[DateTimeOffset]::Now.ToString('o')}|ConvertTo-Json -Depth 8
  $record|Set-Content (Join-Path $dir 'tool-checks.json') -Encoding utf8
  $record|Set-Content (Join-Path $dir "tool-checks-$([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-ffff')).json") -Encoding utf8
}
