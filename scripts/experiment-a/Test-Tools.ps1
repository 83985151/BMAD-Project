param([string]$PackageDirectory=(Join-Path $PSScriptRoot '../../docs/testing/experiment-a/packages'))
$ErrorActionPreference='Stop'
$results=[Collections.Generic.List[object]]::new()
foreach ($file in Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.ps1') {
  $tokens=$null; $errors=$null
  [void][Management.Automation.Language.Parser]::ParseFile($file.FullName,[ref]$tokens,[ref]$errors)
  if ($errors.Count) { throw ($errors | Out-String) }
  $results.Add(@{check="parse/$($file.Name)";passed=$true})
}
$verified=& (Join-Path $PSScriptRoot 'Verify-Packages.ps1') -PackageDirectory $PackageDirectory
if (-not $verified.verified) { throw 'Verification missing' }; $results.Add(@{check='frozen-packages';passed=$true})
$temp=Join-Path $PSScriptRoot ('../../.local/package-test-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $temp | Out-Null
try {
  Copy-Item -Path (Join-Path $PackageDirectory 'shared-*') -Destination $temp
  Add-Content -LiteralPath (Join-Path $temp 'shared-base-Y.zip') -Value 'tamper'
  $rejected=$false
  try { $null=& (Join-Path $PSScriptRoot 'Verify-Packages.ps1') -PackageDirectory $temp } catch { $rejected=$true }
  if (-not $rejected) { throw 'Tampered archive accepted' }
  $results.Add(@{check='tampered-package-rejected';passed=$true})
} finally {
  # No recursive deletion: only files this test just created in a unique directory.
  Get-ChildItem -LiteralPath $temp -File | Remove-Item -Force
  Remove-Item -LiteralPath $temp
}
. (Join-Path $PSScriptRoot 'Fixtures.ps1')
$sql=New-ExperimentFixtureSql ('$2a$10$'+('a'*53))
if ([regex]::Matches($sql,'INSERT INTO club_event\(').Count -ne 30 -or [regex]::Matches($sql,'INSERT INTO event_review_history\(').Count -ne 30) { throw 'Fixture cardinality failure' }
$results.Add(@{check='fixture-30-per-group';passed=$true})
$results | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $PSScriptRoot '../../docs/verification/B-experiment-a-readiness/tool-tests.json')
$results | ConvertTo-Json -Depth 5
