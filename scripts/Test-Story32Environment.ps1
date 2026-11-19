#requires -Version 7.5
# 显式环境工具自检：会修改并重置该隔离环境夹具，不用于ID-D1或Q14验收。
param([Parameter(Mandatory)][ValidatePattern('^[a-z0-9-]{1,40}$')][string]$Name,
      [string]$JavaHome = 'C:/Program Files/Java/jdk-17.0.18')
$ErrorActionPreference='Stop'
$tool=Join-Path $PSScriptRoot 'Story32-Environment.ps1'
$toolParams=@{Name=$Name;JavaHome=$JavaHome}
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
function Reject($action){$rejected=$false;try{& $tool -Action $action @toolParams}catch{$rejected=$true};Check "$action-refused" $rejected}
try{
  & $tool -Action Start @toolParams
  $startedByCheck=$true
  Check 'real-boot-health' (Health)
  Reject 'Start';Check 'duplicate-start-preserves-running-environment' (Health)
  Reject 'Reset';Check 'live-reset-refusal-preserves-running-environment' (Health)
  & $tool -Action Verify @toolParams
  Check 'verification-preserves-running-environment' (Health)
  . (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
  $db=@{Home=$runtime.mysqlHome;Port=$runtime.dbPort}
  $rootPassword=Get-PlainCredential (Join-Path $dir 'root.xml')
  $checksum=Invoke-LocalSql $db 'root' $rootPassword "SELECT checksum FROM club_events.flyway_schema_history WHERE version='1';"
  if($checksum -notmatch '^-?[0-9]+$'){throw '迁移校验和不是整数，停止自检'}
  try {
    [void](Invoke-LocalSql $db 'root' $rootPassword "UPDATE club_events.flyway_schema_history SET checksum=CASE WHEN checksum=2147483647 THEN checksum-1 ELSE checksum+1 END WHERE version='1';")
    Reject 'Verify';Check 'checksum-mismatch-preserves-running-environment' (Health)
  } finally {
    [void](Invoke-LocalSql $db 'root' $rootPassword "UPDATE club_events.flyway_schema_history SET checksum=$checksum WHERE version='1';")
  }
  & $tool -Action Verify @toolParams
  Check 'restored-migration-checksum-validates' (Health)
  $hasReceipts=(Invoke-LocalSql $db 'root' $rootPassword "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='club_events' AND table_name='registration_cancellation_request';") -ceq '1'
  if($hasReceipts){
    # 仅构造重置工具的FK夹具，不冒充真实学生取消或递补验收。
    [void](Invoke-LocalSql $db 'root' $rootPassword @'
USE club_events;
START TRANSACTION;
SET @rid=(SELECT c.registration_id FROM registration_current c JOIN app_user u USING(user_id) WHERE c.event_id=2 AND u.username='s32_seed_1');
SET @uid=(SELECT user_id FROM registration_current WHERE registration_id=@rid);
UPDATE registration_current SET state='CANCELLED',version_no=2 WHERE registration_id=@rid;
INSERT INTO registration_history(registration_id,round_no,version_after,action,from_state,to_state,occurred_at,operator_user_id,wait_seq)
VALUES(@rid,1,2,'STUDENT_CANCEL','EFFECTIVE','CANCELLED',UTC_TIMESTAMP(3),@uid,NULL);
INSERT INTO registration_cancellation_request(user_id,request_id,event_id,registration_id,expected_round,expected_version,reason_normalized,cancelled_version,cancel_history_id,completed_at)
VALUES(@uid,'s32-reset-fk-check',2,@rid,1,1,NULL,2,LAST_INSERT_ID(),UTC_TIMESTAMP(3));
COMMIT;
'@)
    Check 'cancellation-receipt-fk-fixture-created' ((Invoke-LocalSql $db 'root' $rootPassword 'SELECT COUNT(*) FROM club_events.registration_cancellation_request;') -ceq '1')
  }
  [void](Invoke-LocalSql $db 'root' $rootPassword "USE club_events; UPDATE club SET status='DISABLED' WHERE club_id=1; UPDATE club_event SET deadline='2000-01-01' WHERE event_id=1; UPDATE registration_queue SET last_seq=50 WHERE event_id=2;")
  Reject 'Verify';Check 'invalid-fixture-rejection-preserves-running-environment' (Health)
  if ($startedByCheck) { & $tool -Action Stop @toolParams }
  & $tool -Action Reset @toolParams
  & $tool -Action Verify @toolParams
  if($hasReceipts){
    # Verify退出时已关闭本次数据库；核对其实际写入的具名检查，不重新连接停止的实例。
    $latest=Get-ChildItem -LiteralPath $dir -Filter 'verification-*.json' | Sort-Object LastWriteTimeUtc -Descending | Select-Object -First 1
    $verified=Get-Content -Raw -LiteralPath $latest.FullName | ConvertFrom-Json
    $receiptCheck=@($verified.fixtureChecks | Where-Object { $_.name -ceq 'cancellation-receipts-empty' })
    Check 'receipt-fk-reset-and-verification' ($receiptCheck.Count -eq 1 -and $receiptCheck[0].passed -and $receiptCheck[0].actual -ceq '0')
  }
  $backups=@(Get-ChildItem $dir -Filter 'before-reset-*.json' | Where-Object { (Get-Content -Raw $_.FullName) -match '50' })
  Check 'pre-reset-evidence-preserved' ($backups.Count -gt 0)
  $original=[IO.File]::ReadAllText($stateFile)
  try{
    $bad=$original|ConvertFrom-Json;$bad.dbPort=3307
    [IO.File]::WriteAllText($stateFile,($bad|ConvertTo-Json -Depth 8))
    Reject 'Reset'
  }finally{[IO.File]::WriteAllText($stateFile,$original)}
  $rejected=$false;try{& $tool -Action Prepare @toolParams}catch{$rejected=$true}
  Check 'repeat-prepare-refuses-overwrite' $rejected
  $mismatch=@($keys|Where-Object{[Environment]::GetEnvironmentVariable($_,'Process') -cne $previous[$_]})
  Check 'process-environment-restored' ($mismatch.Count -eq 0)
  $residue=@(Get-CimInstance Win32_Process|Where-Object{$_.Name -in @('java.exe','mysqld.exe') -and $_.CommandLine -and ($_.CommandLine.Contains($runtime.config) -or $_.CommandLine.Contains($runtime.jar))})
  Check 'independent-process-residue-zero' ($residue.Count -eq 0)
  $completed=$true
}finally{
  if ($startedByCheck) { & $tool -Action Stop @toolParams }
  $record=@{scope='B环境工具自检，非ID-D1功能测试或真实学生计时';completed=$completed;checks=$results;q14='NOT_RUN';at=[DateTimeOffset]::Now.ToString('o')}|ConvertTo-Json -Depth 8
  $record|Set-Content (Join-Path $dir 'tool-checks.json') -Encoding utf8
  $record|Set-Content (Join-Path $dir "tool-checks-$([DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-ffff')).json") -Encoding utf8
}
