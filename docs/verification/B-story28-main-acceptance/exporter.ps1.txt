#requires -Version 7.5
param([Parameter(Mandatory)][string]$RunDirectory)
$ErrorActionPreference='Stop'
$repoRoot=Split-Path $PSScriptRoot -Parent
$run=(Resolve-Path -LiteralPath $RunDirectory).Path
$allowed=[IO.Path]::GetFullPath((Join-Path $repoRoot '.local/story28-main-acceptance')).TrimEnd('\')+'\'
if(-not $run.StartsWith($allowed,[StringComparison]::OrdinalIgnoreCase) -or (Split-Path $run -Leaf) -notmatch '^[0-9a-f]{12}$'){throw '只接受本仓库定向验收的独立运行目录'}
$out=Join-Path $repoRoot 'docs/verification/B-story28-main-acceptance'
if(Test-Path -LiteralPath (Join-Path $run 'failure.json')){throw '运行包含失败记录，拒绝导出为成功证据'}
$summary=Get-Content -Raw (Join-Path $run 'summary.json')|ConvertFrom-Json -DateKind String
if($summary.execution -ne 'PASS' -or @($summary.checks|Where-Object {-not $_.passed}).Count -or -not $summary.processCleanupCompleted -or -not $summary.environmentRestored -or $summary.independentOwnedProcessResidue -ne 0){throw '拒绝导出未通过或未清理完成的运行'}
$runner=Join-Path $PSScriptRoot 'Test-EventCancellationMainAcceptance.ps1'
$bound=@($summary.sourceFiles|Where-Object path -eq 'scripts/Test-EventCancellationMainAcceptance.ps1')
if($bound.Count -ne 1 -or (Get-FileHash -LiteralPath $runner -Algorithm SHA256).Hash -cne $bound[0].sha256){throw '当前运行器字节与成功摘要不符'}
[void](New-Item -ItemType Directory -Force -Path $out)
foreach($name in @('summary.json','personal-before.json','personal-after.json','public-before.json','public-after.json','rejected-http.json','identities.json','s01-new-histories.json','reason-hex.json','activity-audit.json')){
 Copy-Item -LiteralPath (Join-Path $run $name) -Destination (Join-Path $out $name)
}
# 完整原值比较已在运行器执行；仅导出副本替换最后一列内部snapshot，不修改本地原件。
foreach($pair in @(@('s01-before.json','before.json'),@('s01-after.json','after.json'),@('rejected-reads-before.json','rejected-before.json'),@('rejected-reads-after.json','rejected-after.json'))){
 $snapshot=Get-Content -Raw (Join-Path $run $pair[0])|ConvertFrom-Json -AsHashtable -DateKind String
 foreach($table in @('event_review_history','event_cancellation_history')){
  $lines=@();foreach($line in ($snapshot[$table] -split "`n")){if($line){$tab=$line.LastIndexOf("`t");if($tab -lt 0){throw '审计快照列格式不符'};$lines+=$line.Substring(0,$tab)+"`tREDACTED_INTERNAL_SNAPSHOT"}}
  $snapshot[$table]=$lines -join "`n"
 }
 $snapshot|ConvertTo-Json -Depth 20|Set-Content -Encoding utf8 (Join-Path $out $pair[1])
}
$result=Get-Content -Raw (Join-Path $run 'cancellation-result.json')|ConvertFrom-Json -AsHashtable -DateKind String
foreach($key in @('editToken','reviewToken','cancellationToken')){[void]$result.Remove($key);if($result.event){[void]$result.event.Remove($key)}}
$result|ConvertTo-Json -Depth 20|Set-Content -Encoding utf8 (Join-Path $out 'cancellation-result.json')
foreach($pair in @(@('build.log','build-log.txt'),@('backend.log','boot-log.txt'))){
 $text=[Text.UTF8Encoding]::new($false,$true).GetString([IO.File]::ReadAllBytes((Join-Path $run $pair[0])))
 if($text.Contains([char]0xfffd)){throw '日志存在不可逆替换字符，拒绝发布'}
 Copy-Item -LiteralPath (Join-Path $run $pair[0]) -Destination (Join-Path $out $pair[1])
}
Copy-Item -LiteralPath $runner -Destination (Join-Path $out 'runner.ps1.txt')
Copy-Item -LiteralPath $PSCommandPath -Destination (Join-Path $out 'exporter.ps1.txt')
$results=[ordered]@{baselineMain=$summary.baselineMain;sourceRevision=$summary.revision;run=(Split-Path $run -Leaf);acceptanceBatches=1;internalChecks=$summary.checks.Count;passed=@($summary.checks|Where-Object passed).Count;failed=0;execution='PASS';formalCReview='PENDING_FINAL_INCREMENT';productionCodeChanged=$false;migrationsChanged=$false;registrationDataOrigin='isolated MIXED fixture; no student cancellation or registration HTTP claim';redaction='仅共享副本移除响应令牌及替换审计snapshot末列，七表原值已在本地比较';exporterSha256=(Get-FileHash -LiteralPath $PSCommandPath -Algorithm SHA256).Hash;priorSuiteRerun=$false;wholeStoryStatus=$summary.wholeStoryStatus;scopeExclusions=@('Story3.2完整本人列表/历史页面','Story3.5跨社团名单','Story3.6导出','未执行的恢复分支及项目级P95');environmentRestored=$summary.environmentRestored;processCleanupCompleted=$summary.processCleanupCompleted;ownedResidue=$summary.independentOwnedProcessResidue}
$results|ConvertTo-Json -Depth 10|Set-Content -Encoding utf8 (Join-Path $out 'results.json')
$files=@(Get-ChildItem -LiteralPath $out -File -Recurse|Where-Object Name -ne 'manifest.json'|Sort-Object FullName|ForEach-Object{[ordered]@{path=[IO.Path]::GetRelativePath($out,$_.FullName).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant();bytes=$_.Length}})
[ordered]@{algorithm='SHA256';files=$files}|ConvertTo-Json -Depth 8|Set-Content -Encoding utf8 (Join-Path $out 'manifest.json')
Write-Host "已导出脱敏证据，保留原始运行目录；$($summary.checks.Count)条内部断言，$($files.Count)个索引文件。"
