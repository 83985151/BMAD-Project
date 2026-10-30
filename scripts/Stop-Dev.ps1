param([switch]$KeepDatabase)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$paths=Get-LocalDevPaths
$processFile=Join-Path $paths.Local 'dev-processes.json'
if(Test-Path -LiteralPath $processFile){
  $state=Get-Content -LiteralPath $processFile -Raw | ConvertFrom-Json -AsHashtable
  foreach($key in @('frontend','backend')){
    if($state[$key] -and (Assert-ProjectProcess ([int]$state[$key]) $paths.Repo)){
      Stop-Process -Id ([int]$state[$key])
      Wait-ProjectProcessExit ([int]$state[$key]) $paths.Repo
      Write-Host "Stopped project $key."
    }
  }
  Remove-Item -LiteralPath $processFile
}
$runtimeFile=Join-Path $paths.Db 'runtime.json'
if(-not $KeepDatabase -and (Test-Path -LiteralPath $runtimeFile)){
  $runtime=Get-Content -LiteralPath $runtimeFile -Raw | ConvertFrom-Json
  if(Test-LocalPort $runtime.Port){
    $serverId=[int](Get-Content -LiteralPath $runtime.PidFile -Raw).Trim()
    if(Assert-ProjectProcess $serverId $runtime.Config){
      [void](Invoke-LocalSql $runtime 'root' (Get-PlainCredential $runtime.RootCredential) 'SHUTDOWN;')
      Wait-ProjectProcessExit $serverId $runtime.Config
      Write-Host 'Project MySQL stopped cleanly; data and credentials preserved.'
    }
  }
}
