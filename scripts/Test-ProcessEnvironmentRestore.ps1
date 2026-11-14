#requires -Version 7.5
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$prefix = 'BMAD_ENV_RESTORE_' + [guid]::NewGuid().ToString('N')
$names = @(($prefix+'_ABSENT'), ($prefix+'_EMPTY'), ($prefix+'_VALUE'), ($prefix+'_UNRELATED'))
$entry = @{}
foreach ($name in $names) { $entry[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
$checks = 0
function Assert-ExactState([string]$Name, [object]$Expected) {
  $actual = [Environment]::GetEnvironmentVariable($Name, 'Process')
  if (($null -eq $Expected) -ne ($null -eq $actual) -or
      ($null -ne $Expected -and -not [StringComparer]::Ordinal.Equals($Expected, $actual))) {
    throw '环境状态回归检查失败；不输出变量值'
  }
}
try {
  foreach ($fail in @($false, $true)) {
    [Environment]::SetEnvironmentVariable($names[0], [NullString]::Value, 'Process')
    [Environment]::SetEnvironmentVariable($names[1], '', 'Process')
    [Environment]::SetEnvironmentVariable($names[2], 'LocalTestValue=中文 42', 'Process')
    [Environment]::SetEnvironmentVariable($names[3], 'untouched', 'Process')
    Assert-ExactState $names[0] $null
    Assert-ExactState $names[1] ''
    $snapshot = @{}
    foreach ($name in $names[0..2]) { $snapshot[$name] = [Environment]::GetEnvironmentVariable($name, 'Process') }
    $failureObserved = $false
    try {
      try {
        foreach ($name in $names[0..2]) { [Environment]::SetEnvironmentVariable($name, 'temporary-test-value', 'Process') }
        if ($fail) { throw [InvalidOperationException]::new('controlled-test-failure') }
      } finally { Restore-ProcessEnvironmentSnapshot -Snapshot $snapshot }
    } catch {
      if (-not $fail -or $_.Exception.Message -ne 'controlled-test-failure') { throw }
      $failureObserved = $true
    }
    foreach ($name in $names[0..2]) { Assert-ExactState $name $snapshot[$name]; $checks++ }
    Assert-ExactState $names[3] 'untouched'; $checks++
    if ($fail -ne $failureObserved) { throw '异常路径未按预期执行' }
    # 重复恢复仍保持null/空串/已有值，不能制造空变量。
    Restore-ProcessEnvironmentSnapshot -Snapshot $snapshot
    foreach ($name in $names[0..2]) { Assert-ExactState $name $snapshot[$name]; $checks++ }
  }
  # 执行八份验证脚本的真实finally，注入清理异常后验证环境恢复。
  foreach ($scriptName in @('Test-ClubManagement.ps1', 'Test-ClubManagementHttp.ps1', 'Test-EventCreation.ps1', 'Test-EventCreationHttp.ps1', 'Test-EventCapacity.ps1', 'Test-EventRegistrationClosure.ps1', 'Test-EventCancellation.ps1', 'Test-EventCancellationHttp.ps1')) {
    $tokens=$null; $parseErrors=$null
    $ast=[Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot $scriptName),[ref]$tokens,[ref]$parseErrors)
    if ($parseErrors.Count) { throw '验证脚本语法解析失败' }
    $blocks=@($ast.FindAll({ param($node)
      $node -is [Management.Automation.Language.TryStatementAst] -and $node.Finally -and
      $node.Finally.Extent.Text.Contains('Restore-ProcessEnvironmentSnapshot') -and
      $node.Finally.Extent.Text.Contains('.Kill()')
    },$true))
    if ($blocks.Count -ne 1) { throw '不能唯一定位真实清理与恢复finally' }
    $snapshot=@{}
    foreach ($name in $names[0..2]) { $snapshot[$name]=[Environment]::GetEnvironmentVariable($name,'Process');[Environment]::SetEnvironmentVariable($name,'changed-by-caller-test','Process') }
    $previous=$snapshot; $prior=$snapshot; $envNames=@($snapshot.Keys)
    $fixture=[pscustomobject]@{HasExited=$false}
    $fixture | Add-Member -MemberType ScriptMethod -Name Refresh -Value {}
    $fixture | Add-Member -MemberType ScriptMethod -Name Kill -Value { throw [InvalidOperationException]::new('controlled-cleanup-failure') }
    $server=$fixture; $backend=$fixture; $mysql=$null; $ownsConnectedServer=$false
    $cancelBackend=$fixture;$cancelMysql=$null;$cancelOwned=@{};$primaryFailure=$null
    $observed=$false
    try {
      $body=($blocks[0].Finally.Statements | ForEach-Object {$_.Extent.Text}) -join "`n"
      & ([scriptblock]::Create($body))
    } catch {
      if ($_.Exception.Message -notmatch 'controlled-cleanup-failure') { throw }
      $observed=$true
    }
    if (-not $observed) { throw '未触发预期清理异常' }
    foreach ($name in $names[0..2]) { Assert-ExactState $name $snapshot[$name]; $checks++ }
  }
  # New HTTP harness: execute its actual finally with observable, entirely in-memory processes.
  # No real process is stopped by these fault injections.
  $httpFinally=$body # The last script above is Test-EventCancellationHttp.ps1.
  foreach($scenario in @('backend-failure','mysql-failure','primary-failure','stale-handle')){
    & {
      param($scenario,$httpFinally)
      $snapshot=@{}
      foreach($name in $names[0..2]){$snapshot[$name]=[Environment]::GetEnvironmentVariable($name,'Process');[Environment]::SetEnvironmentVariable($name,'fault-injection','Process')}
      $prior=$snapshot;$primaryFailure=$null;$cancelOwned=@{}
      $cancelBackend=[pscustomobject]@{HasExited=$false;Attempted=$false;Fail=($scenario -in @('backend-failure','primary-failure'))}
      $cancelMysql=[pscustomobject]@{HasExited=$false;Attempted=$false;Fail=($scenario -in @('mysql-failure','primary-failure'))}
      foreach($processFixture in @($cancelBackend,$cancelMysql)){
        $processFixture|Add-Member -MemberType ScriptMethod -Name Refresh -Value {}
        $processFixture|Add-Member -MemberType ScriptMethod -Name Kill -Value {$this.Attempted=$true;if($this.Fail){throw 'controlled-cleanup-failure'};$this.HasExited=$true}
        $processFixture|Add-Member -MemberType ScriptMethod -Name WaitForExit -Value {param($milliseconds) return $this.HasExited}
      }
      # Shadow only within this fixture scope; never call mysqladmin or kill another run.
      function Invoke-PrivateNative {throw 'controlled-shutdown-failure'}
      $MySqlHome=$PSScriptRoot;$dbPort=0;$rootSecret='';$appSecret=''
      if($scenario -eq 'stale-handle'){
        $cancelBackend.HasExited=$true;$cancelMysql.HasExited=$true
        $self=Get-Process -Id $PID
        $cancelOwned.backendId=$self.Id;$cancelOwned.backendStart=$self.StartTime.Ticks
      }
      $expected=if($scenario -eq 'primary-failure'){'controlled-primary-failure'}elseif($scenario -eq 'stale-handle'){'PID清理后仍存活'}else{'controlled-cleanup-failure'}
      $observed=$false
      try {
        try {if($scenario -eq 'primary-failure'){throw 'controlled-primary-failure'}}
        catch {$primaryFailure=$_;throw}
        finally {& ([scriptblock]::Create($httpFinally))}
      } catch {if($_.Exception.Message -notmatch $expected){throw};$observed=$true}
      if(-not $observed){throw "未触发清理回归场景：$scenario"}
      if($scenario -ne 'stale-handle' -and -not $cancelMysql.Attempted){throw '后端清理异常阻止了MySQL清理'}
      foreach($name in $names[0..2]){Assert-ExactState $name $snapshot[$name]}
    } $scenario $httpFinally
    $checks+=4 # three exact environment states plus cleanup/error-order assertion
  }
  Write-Output ('进程环境恢复：' + $checks + '项检查通过，含八份验证脚本的真实finally清理异常路径。')
} finally { Restore-ProcessEnvironmentSnapshot -Snapshot $entry }
