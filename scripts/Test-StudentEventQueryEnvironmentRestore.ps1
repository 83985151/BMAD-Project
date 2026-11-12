#requires -Version 7.5
param(
  [string]$Maven = 'C:\Users\lenovo\Documents\Codex\apache-maven-3.9.9\bin\mvn.cmd'
)

$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$target = Join-Path $PSScriptRoot 'Test-StudentEventQueryMySql.ps1'
$names = @(
  'STUDENT_EVENT_MYSQL_TEST',
  'STUDENT_EVENT_TEST_URL',
  'STUDENT_EVENT_TEST_USER',
  'STUDENT_EVENT_TEST_PASSWORD',
  'MYSQL_PWD'
)
$entry = @{}
foreach ($name in $names) {
  $entry[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
}

function Assert-ExactEnvironment([System.Collections.IDictionary]$Expected) {
  foreach ($name in $Expected.Keys) {
    $actual = [Environment]::GetEnvironmentVariable($name, 'Process')
    $wanted = $Expected[$name]
    if (($null -eq $wanted) -ne ($null -eq $actual) -or
        ($null -ne $wanted -and -not [StringComparer]::Ordinal.Equals($wanted, $actual))) {
      throw "环境变量恢复失败：$name（不输出变量值）"
    }
  }
}

try {
  $cases = @(
    @{ Name = '成功'; SimulateFailure = $false },
    @{ Name = '异常'; SimulateFailure = $true }
  )
  $checks = 0
  foreach ($case in $cases) {
    [Environment]::SetEnvironmentVariable($names[0], [NullString]::Value, 'Process')
    [Environment]::SetEnvironmentVariable($names[1], '', 'Process')
    [Environment]::SetEnvironmentVariable($names[2], 'caller-user', 'Process')
    [Environment]::SetEnvironmentVariable($names[3], 'caller-password', 'Process')
    [Environment]::SetEnvironmentVariable($names[4], 'caller-mysql-password', 'Process')
    $expected = @{}
    foreach ($name in $names) {
      $expected[$name] = [Environment]::GetEnvironmentVariable($name, 'Process')
    }

    $failureObserved = $false
    try {
      & $target -Maven $Maven -SimulateFailureAfterEnvironmentMutation:$case.SimulateFailure
    } catch {
      if (-not $case.SimulateFailure -or $_.Exception.Message -notmatch 'controlled-environment-restore-failure') { throw }
      $failureObserved = $true
    }
    if ($failureObserved -ne $case.SimulateFailure) {
      throw "$($case.Name)路径没有产生预期结果"
    }
    Assert-ExactEnvironment -Expected $expected
    $checks += $names.Count
  }
  Write-Output "学生活动查询脚本环境恢复：$checks 项检查通过（成功与异常路径）。"
} finally {
  Restore-ProcessEnvironmentSnapshot -Snapshot $entry
}
