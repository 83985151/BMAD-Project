$ErrorActionPreference='Stop'
$ast=[Management.Automation.Language.Parser]::ParseFile((Resolve-Path './scripts/experiment-a/Invoke-Smoke.ps1'),[ref]$null,[ref]$null)
foreach($name in @('Start-Owned','Wait-OwnedProcess','Assert-InputHashes','Assert-FrozenMigrations','Read-SurefireSummary')) {
 $node=$ast.Find({param($node) $node -is [Management.Automation.Language.FunctionDefinitionAst] -and $node.Name -eq $name},$true)
 Invoke-Expression $node.Extent.Text
}
$held=[Collections.Generic.List[Diagnostics.Process]]::new()
try {
 $shell=(Get-Command pwsh).Source
 $one=Start-Owned $shell @('-NoProfile','-Command','Start-Sleep -Seconds 30')
 $two=Start-Owned $shell @('-NoProfile','-Command','Start-Sleep -Seconds 30')
 if(Wait-OwnedProcess $one 1){throw 'Timeout did not trigger'}
 if(-not $one.HasExited -or $two.HasExited){throw 'Wrong process stopped'}
} finally { foreach($p in $held){if(-not $p.HasExited){$p.Kill($true);[void]$p.WaitForExit(5000)}} }
$root=Join-Path $PWD ('.local/review-tool-test-'+[guid]::NewGuid().ToString('N'))
$backend=Join-Path $root 'backend';$reports=Join-Path $backend 'target/surefire-reports'
New-Item -ItemType Directory -Path $reports | Out-Null
Set-Content (Join-Path $reports 'TEST-fixture.xml') '<testsuite tests="7" failures="1" errors="1" skipped="2"/>'
$summary=Read-SurefireSummary $backend
if($summary.tests -ne 7 -or $summary.failures -ne 1 -or $summary.errors -ne 1 -or $summary.skipped -ne 2){throw 'Surefire count mismatch'}
$frozen=Join-Path $root 'frozen';$candidate=Join-Path $root 'candidate'
$relative='backend/src/main/resources/db/migration'
New-Item -ItemType Directory -Path (Join-Path $frozen $relative),(Join-Path $candidate $relative) | Out-Null
foreach($i in 1..9){Set-Content (Join-Path (Join-Path $frozen $relative) "V${i}__frozen.sql") "SELECT $i;";Copy-Item (Join-Path (Join-Path $frozen $relative) "V${i}__frozen.sql") (Join-Path $candidate $relative)}
Assert-FrozenMigrations $frozen $candidate
Add-Content (Join-Path (Join-Path $candidate $relative) 'V1__frozen.sql') 'changed'
$rejected=$false;try{Assert-FrozenMigrations $frozen $candidate}catch{$rejected=$true};if(-not $rejected){throw 'Changed migration accepted'}
$inputs=Join-Path $root 'inputs';New-Item -ItemType Directory -Path $inputs|Out-Null
Set-Content (Join-Path $inputs 'file') 'original'
$hashes=@(@{path='file';sha256=(Get-FileHash (Join-Path $inputs 'file')).Hash.ToLowerInvariant()})
Assert-InputHashes $inputs $hashes
Set-Content (Join-Path $inputs 'added') 'added'
$rejected=$false;try{Assert-InputHashes $inputs $hashes}catch{$rejected=$true};if(-not $rejected){throw 'Added input accepted'}
'Changed-tool tests passed: owned timeout stops only target, Surefire actual counts, frozen migration tamper rejection, exact post-build input inventory.'
