$ErrorActionPreference='Stop'
$script=Join-Path $PSScriptRoot 'Invoke-Smoke.ps1'
$errors=$null;$tokens=$null
$ast=[Management.Automation.Language.Parser]::ParseFile($script,[ref]$tokens,[ref]$errors)
if($errors.Count){throw ($errors | Out-String)}
foreach($name in @('New-BlockedCandidateEvaluation','Save-BlockedCandidateEvaluation','Promote-CandidateEvaluation')) {
 $node=$ast.Find({param($node) $node -is [Management.Automation.Language.FunctionDefinitionAst] -and $node.Name -eq $name},$true)
 Invoke-Expression $node.Extent.Text
}
$root=Join-Path (Resolve-Path (Join-Path $PSScriptRoot '../..')) ('.local/recording-test-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $root | Out-Null
$checks=0
foreach($group in @('X','Y')) {
 foreach($stage in @('PACKAGE_VERIFICATION','CANDIDATE_INPUT_VALIDATION','BUILD_FAILURE','CANDIDATE_TEST_FAILURE','BUILD_TIMEOUT','EVALUATOR_EXECUTION')) {
  $file=Join-Path $root "$group-$stage.json"
  $report=[ordered]@{}
  # Exercise the same persistence function used by the production catch path.
  Save-BlockedCandidateEvaluation $report $group $stage $file
  $actual=Get-Content -Raw -LiteralPath $file | ConvertFrom-Json
  if($actual.denominator -ne 10 -or $actual.cases.Count -ne 10 -or $actual.passed -ne 0 -or $actual.executed -ne 0 -or $actual.notRun -ne 10 -or $actual.scoreable){throw 'Invalid blocked totals'}
  if(($actual.cases.id -join ',') -ne '1,2,3,4,5,6,7,8,9,10'){throw 'Frozen case IDs lost'}
  if(@($actual.cases | Where-Object {$_.status -ne 'NOT_RUN' -or $_.passed -or $_.scoreable -or -not $_.reason -or $_.actual.outcome -ne 'NOT_RUN'}).Count){throw 'Unexecuted case treated as scoreable/pass'}
  if($actual.blockingStage -ne $stage -or $actual.group -ne $group){throw 'Stage/group lost'}
  if($report.candidateEvaluation -ne 'NOT_RUN' -or $report.candidatePassed -ne 0 -or $report.candidateScoreable -or $report.candidateBlockingStage -ne $stage){throw 'Failure summary inconsistent with per-case record'}
  $checks++
 }
 $valid=[ordered]@{group=$group;experimentExecuted=$false;evaluationOnly=$true;denominator=10;passed=5;cases=@((New-BlockedCandidateEvaluation $group 'TEST').cases | ForEach-Object {
  $pass=$_.id -le 5
  @{id=$_.id;expected=$_.expected;passed=$pass;actual=@{outcome=$(if($pass){'PASSED'}else{'FAILED'})}}
 })}
 $json=$valid | ConvertTo-Json -Depth 10
 $attempt=Join-Path $root "$group-attempt.json"
 $destination=Join-Path $root "$group-final.json"
 $mutations=@(
  {param($s) $s.group='OTHER'},
  {param($s) $s.denominator='10'},
  {param($s) $s.cases[1].id=1},
  {param($s) $s.cases[0].id=0},
  {param($s) $s.cases[0].id=$true},
  {param($s) $s.cases=@($s.cases | Select-Object -First 9)},
  {param($s) $s.cases[0].passed='true'},
  {param($s) $s.cases[0].PSObject.Properties.Remove('passed')},
  {param($s) $s.passed=10},
  {param($s) $s.passed='5'},
  {param($s) $s.cases[0].actual.outcome='NOT_RUN'},
  {param($s) $s.cases[0].expected='Changed requirement'},
  {param($s) $s.experimentExecuted=$true}
 )
 foreach($mutate in $mutations) {
  $score=$json | ConvertFrom-Json
  & $mutate $score
  $score | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath $attempt
  $report=[ordered]@{}; Save-BlockedCandidateEvaluation $report $group 'EVALUATOR_EXECUTION' $destination
  $before=(Get-FileHash -LiteralPath $destination).Hash
  $attemptHash=(Get-FileHash -LiteralPath $attempt).Hash
  $rejected=$false
  try {Promote-CandidateEvaluation $attempt $destination $group | Out-Null}catch{$rejected=$true}
  if(-not $rejected -or (Get-FileHash -LiteralPath $destination).Hash -ne $before -or (Get-FileHash -LiteralPath $attempt).Hash -ne $attemptHash){throw 'Corrupt score accepted or evidence/NOT_RUN overwritten'}
  # This is also the real catch helper, not an independent reconstruction of its records.
  Save-BlockedCandidateEvaluation $report $group 'EVALUATOR_EXECUTION' $destination
  if((Get-FileHash -LiteralPath $attempt).Hash -ne $attemptHash){throw 'Failure persistence overwrote original attempt'}
  $checks++
 }
 $json | Set-Content -LiteralPath $attempt
 $promoted=Promote-CandidateEvaluation $attempt $destination $group
 $actual=Get-Content -Raw -LiteralPath $destination | ConvertFrom-Json
 if($promoted.passed -ne 5 -or $actual.passed -ne 5 -or (Get-FileHash -LiteralPath $attempt).Hash -ne (Get-FileHash -LiteralPath $destination).Hash){throw 'Valid score was not promoted intact'}
 $checks++
 # Full entry path: package failure before database/build/candidate execution.
 $evidence=Join-Path $root "entry-$group"
 $failed=$false
 try { & $script -JavaHome 'unused' -Maven 'unused' -MySqlHome 'unused' -EvidenceDirectory $evidence -PackageDirectory (Join-Path $root 'missing-packages') -CandidateDirectory (Join-Path $root 'unused-candidate') -EvaluationGroup $group | Out-Null } catch {$failed=$true}
 if(-not $failed){throw 'Failed entry unexpectedly returned success'}
 $pointer=Get-Content -Raw (Join-Path $evidence 'smoke-latest.json') | ConvertFrom-Json
 $run=Join-Path $evidence $pointer.runId
 $record=Get-Content -Raw (Join-Path $run 'candidate-evaluation.json') | ConvertFrom-Json
 $result=Get-Content -Raw (Join-Path $run 'smoke-result.json') | ConvertFrom-Json
 if($record.cases.Count -ne 10 -or $record.passed -ne 0 -or $record.notRun -ne 10 -or $record.blockingStage -ne 'PACKAGE_VERIFICATION' -or $result.preparationSucceeded -or -not $result.cleanup.environmentRestored){throw 'Failed entry lost NOT_RUN records, failure, or cleanup'}
 $checks++
}
# Parse evaluator source without executing it, guarding the frozen ten descriptions.
$expectationsFile=Join-Path $root 'expected.json'
$evaluator=Join-Path $PSScriptRoot 'evaluate.py'
@'
import ast,json,sys
from pathlib import Path
tree=ast.parse(Path(sys.argv[1]).read_text(encoding='utf-8'))
choices=[node for node in ast.walk(tree) if isinstance(node,ast.List) and len(node.elts)==10 and all(isinstance(v,ast.Constant) and isinstance(v.value,str) for v in node.elts)]
expected=next([v.value for v in node.elts] for node in choices if node.elts[0].value=='Anonymous GET returns 401')
Path(sys.argv[2]).write_text(json.dumps(expected),encoding='utf-8')
'@ | python - $evaluator $expectationsFile
if($LASTEXITCODE -ne 0){throw 'Evaluator expectations parse failed'}
$expected=Get-Content -Raw $expectationsFile | ConvertFrom-Json
$actual=(New-BlockedCandidateEvaluation X BUILD_FAILURE).cases.expected
if(($actual | ConvertTo-Json -Compress) -ne ($expected | ConvertTo-Json -Compress)){throw 'Frozen case expectations drifted'}
$checks++
[ordered]@{checks=$checks;passed=$true;scope='Shared production catch persistence, score validation/promotion, stage simulations and two real package-verification entry failures; no candidate, build, database or experiment executed';evidence=$root} | ConvertTo-Json
