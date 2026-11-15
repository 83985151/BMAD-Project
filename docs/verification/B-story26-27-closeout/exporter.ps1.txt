#requires -Version 7.5
param([Parameter(Mandatory)][string]$RunDirectory)
$ErrorActionPreference='Stop'
$repoRoot=Split-Path $PSScriptRoot -Parent
$run=(Resolve-Path -LiteralPath $RunDirectory).Path
$allowed=[IO.Path]::GetFullPath((Join-Path $repoRoot '.local/story26-27-closeout')).TrimEnd('\')+'\'
if(-not $run.StartsWith($allowed,[StringComparison]::OrdinalIgnoreCase) -or (Split-Path $run -Leaf) -notmatch '^[0-9a-f]{12}$'){throw '只接受本仓库容量关闭验收的独立运行目录'}
if(Test-Path -LiteralPath (Join-Path $run 'failure.json')){throw '失败运行不得导出为成功证据'}
$summary=Get-Content -Raw (Join-Path $run 'summary.json')|ConvertFrom-Json -DateKind String
$required=@('fixture-fifo-sequence-opposes-registration-id','fifo-exact-current-row-set','fifo-one-complete-promote-history','promotion-time-in-server-utc-operation-interval-before-deadline','closed-first-refused-with-registration-closed-reason','closed-current-round-retry-zero-writes','closed-expansion-keeps-closure-no-promotion','full-control-event-row-preserved','independent-owned-process-residue-zero')
$names=@($summary.checks|ForEach-Object name)
if($summary.execution -cne 'PASS' -or $summary.cases.Count -ne 1 -or $summary.cases[0] -cne 'capacity-closure-main-http' -or $names.Count -lt 80 -or @($names|Sort-Object -Unique).Count -ne $names.Count -or @($required|Where-Object {$_ -cnotin $names}).Count -or @($summary.checks|Where-Object { $_.passed -isnot [bool] -or $_.passed -ne $true -or [string]::IsNullOrWhiteSpace($_.name) }).Count -or -not $summary.processCleanupCompleted -or -not $summary.environmentRestored -or $summary.independentOwnedProcessResidue -ne 0){throw '拒绝导出结构、必要断言、通过状态或清理状态不完整的运行'}
$runner=Join-Path $PSScriptRoot 'Test-EventCapacityClosureAcceptance.ps1'
$bound=@($summary.sourceFiles|Where-Object path -eq 'scripts/Test-EventCapacityClosureAcceptance.ps1')
if($bound.Count -ne 1 -or (Get-FileHash -LiteralPath $runner -Algorithm SHA256).Hash -cne $bound[0].sha256){throw '运行器字节与成功摘要不符'}
$inventory=@('identities.json','promotion-history.json','promotion-time.json','http-results.json','before.json','after-expansion.json','after-closure.json','after-closed-expansion.json','final.json','build.log','backend.log')
if($summary.evidenceFiles.Count -ne $inventory.Count){throw '原始证据清单不符'}
foreach($name in $inventory){
 $entry=@($summary.evidenceFiles|Where-Object path -ceq $name);$file=Join-Path $run $name
 if($entry.Count -ne 1 -or -not (Test-Path -LiteralPath $file) -or (Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -cne $entry[0].sha256 -or (Get-Item -LiteralPath $file).Length -ne $entry[0].bytes){throw "原始证据已变更或缺失：$name"}
}
$out=Join-Path $repoRoot 'docs/verification/B-story26-27-closeout'
$stage=Join-Path $repoRoot ('.local/story267-export-stage-'+[guid]::NewGuid().ToString('N'))
[void](New-Item -ItemType Directory -Path $stage)
# 先在独立目录完成全部解析及脱敏；失败不能覆盖已发布包。
foreach($name in @('summary.json','identities.json','promotion-history.json','promotion-time.json','http-results.json')){
 [void](Get-Content -Raw (Join-Path $run $name)|ConvertFrom-Json -DateKind String)
 Copy-Item -LiteralPath (Join-Path $run $name) -Destination (Join-Path $stage $name)
}
# 原值比较在运行器完成；仅对共享副本审计末列内部快照脱敏。
foreach($name in @('before','after-expansion','after-closure','after-closed-expansion','final')){
 $snapshot=Get-Content -Raw (Join-Path $run "$name.json")|ConvertFrom-Json -AsHashtable -DateKind String
 foreach($table in @('event_review_history','event_cancellation_history')){
  $lines=@();foreach($line in ($snapshot[$table] -split "`n")){if($line){$tab=$line.LastIndexOf("`t");if($tab -lt 0){throw '审计快照列格式不符'};$lines+=$line.Substring(0,$tab)+"`tREDACTED_INTERNAL_SNAPSHOT"}}
  $snapshot[$table]=$lines -join "`n"
 }
 $snapshot|ConvertTo-Json -Depth 20|Set-Content -Encoding utf8 (Join-Path $stage "$name.json")
}
foreach($pair in @(@('build.log','build-log.txt'),@('backend.log','boot-log.txt'))){
 $text=[Text.UTF8Encoding]::new($false,$true).GetString([IO.File]::ReadAllBytes((Join-Path $run $pair[0])))
 if($text.Contains([char]0xfffd)){throw '日志含不可逆替换字符，拒绝发布'}
 Copy-Item -LiteralPath (Join-Path $run $pair[0]) -Destination (Join-Path $stage $pair[1])
}
Copy-Item -LiteralPath $runner -Destination (Join-Path $stage 'runner.ps1.txt')
Copy-Item -LiteralPath $PSCommandPath -Destination (Join-Path $stage 'exporter.ps1.txt')
[ordered]@{baselineMain=$summary.baselineMain;sourceRevision=$summary.revision;run=(Split-Path $run -Leaf);acceptanceBatches=1;internalChecks=$summary.checks.Count;passed=@($summary.checks|Where-Object passed).Count;failed=0;execution='PASS';formalCReview='PENDING';productionCodeChanged=$false;migrationsChanged=$false;priorSuiteRerun=$false;storyStatuses=$summary.wholeStoryStatus;studentCancellationVerified=$false;reapplyHttpVerified=$false;environmentRestored=$summary.environmentRestored;processCleanupCompleted=$summary.processCleanupCompleted;ownedResidue=$summary.independentOwnedProcessResidue;exporterSha256=(Get-FileHash -LiteralPath $PSCommandPath -Algorithm SHA256).Hash}|ConvertTo-Json -Depth 8|Set-Content -Encoding utf8 (Join-Path $stage 'results.json')
# 说明/来源单独标注；旧运行残留不纳入清单。
$maintained=@('README.md','prior-reviews.json')
foreach($name in $maintained){if(Test-Path -LiteralPath (Join-Path $out $name)){Copy-Item -LiteralPath (Join-Path $out $name) -Destination (Join-Path $stage $name)}}
$generated=@('summary.json','identities.json','promotion-history.json','promotion-time.json','http-results.json','before.json','after-expansion.json','after-closure.json','after-closed-expansion.json','final.json','build-log.txt','boot-log.txt','runner.ps1.txt','exporter.ps1.txt','results.json')
@('* -text whitespace=cr-at-eol','runner.ps1.txt -whitespace','build-log.txt -whitespace','boot-log.txt -whitespace','exporter.ps1.txt -whitespace')|Set-Content -Encoding utf8 (Join-Path $stage '.gitattributes')
$generated+='.gitattributes'
$files=@(@($generated+$maintained)|Sort-Object -Unique|Where-Object {Test-Path -LiteralPath (Join-Path $stage $_)}|ForEach-Object{$f=Get-Item -LiteralPath (Join-Path $stage $_);[ordered]@{path=$_;sha256=(Get-FileHash -LiteralPath $f.FullName -Algorithm SHA256).Hash.ToLowerInvariant();bytes=$f.Length;kind=$(if($_ -in $maintained){'maintained-commentary'}else{'generated-run-artifact'})}})
[ordered]@{algorithm='SHA256';files=$files}|ConvertTo-Json -Depth 8|Set-Content -Encoding utf8 (Join-Path $stage 'manifest.json')
$backup=Join-Path $repoRoot ('.local/story267-export-backup-'+[guid]::NewGuid().ToString('N'))
$moved=$false
try{
 if(Test-Path -LiteralPath $out){Move-Item -LiteralPath $out -Destination $backup;$moved=$true}
 Move-Item -LiteralPath $stage -Destination $out
}catch{
 if($moved -and -not (Test-Path -LiteralPath $out)){Move-Item -LiteralPath $backup -Destination $out}
 throw
}
Write-Host "已导出容量关闭贯通证据：$($summary.checks.Count)条内部断言，一批验收，C正式复核待办。"
