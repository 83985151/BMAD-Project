param([string]$MySqlHome, [switch]$SkipBuild, [string]$MavenRepository)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$paths=Get-LocalDevPaths
& (Join-Path $PSScriptRoot 'Initialize-LocalMySql.ps1') -MySqlHome $MySqlHome
$runtime=Get-Content -LiteralPath (Join-Path $paths.Db 'runtime.json') -Raw | ConvertFrom-Json
$logs=Join-Path $paths.Local 'logs'; [void](New-Item -ItemType Directory -Path $logs -Force)
$processFile=Join-Path $paths.Local 'dev-processes.json'
$state=@{}
if(Test-Path -LiteralPath $processFile) { $state=Get-Content -LiteralPath $processFile -Raw | ConvertFrom-Json -AsHashtable }
if(-not $SkipBuild) {
  Push-Location (Join-Path $paths.Repo 'backend')
  try {
    $settings=Join-Path $paths.Repo 'tools/maven-central-settings.xml'
    $mavenArgs=@('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings,'-DskipTests')
    if($MavenRepository) { $mavenArgs += "-Dmaven.repo.local=$MavenRepository" }
    & mvn.cmd @mavenArgs package
    if($LASTEXITCODE -ne 0) { throw 'Backend packaging failed.' }
  } finally { Pop-Location }
}
$jars=@(Get-ChildItem -LiteralPath (Join-Path $paths.Repo 'backend/target') -Filter '*.jar')
if($jars.Count -ne 1) { throw 'Expected exactly one built application JAR; package the backend first.' }
$jar=$jars[0].FullName
if(Test-LocalPort 8080) {
  if(-not $state.backend -or -not (Assert-ProjectProcess ([int]$state.backend) $jar)) { throw 'Port 8080 belongs to another process; it will not be stopped.' }
} else {
  $previous=@{}
  foreach($key in @('DB_URL','DB_USERNAME','DB_PASSWORD')) { $previous[$key]=[Environment]::GetEnvironmentVariable($key,'Process') }
  try {
    $env:DB_URL="jdbc:mysql://127.0.0.1:$($runtime.Port)/club_events?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai"
    $env:DB_USERNAME='club_dev'
    $env:DB_PASSWORD=Get-PlainCredential $runtime.AppCredential
    $javaEntry=(Get-Command java.exe).Source
    $javaInfo=Invoke-PrivateNative -Executable $javaEntry -Arguments @('-XshowSettings:properties','-version')
    $javaHomeMatch=[regex]::Match($javaInfo.Error + $javaInfo.Out, '(?m)^\s*java[.]home\s*=\s*(.+?)\s*$')
    if($javaInfo.ExitCode -ne 0 -or -not $javaHomeMatch.Success){throw 'Cannot resolve the actual Java installation.'}
    $java=Join-Path $javaHomeMatch.Groups[1].Value.Trim() 'bin/java.exe'
    if(-not (Test-Path -LiteralPath $java)){throw 'Resolved Java executable does not exist.'}
    $javaTemp=Join-Path $paths.Local 'java-tmp'; [void](New-Item -ItemType Directory -Path $javaTemp -Force)
    $backend=Start-Process -FilePath $java -ArgumentList @("-Djdk.net.unixdomain.tmpdir=`"$javaTemp`"",'-jar',"`"$jar`"") -WorkingDirectory (Join-Path $paths.Repo 'backend') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $logs 'backend.out.log') -RedirectStandardError (Join-Path $logs 'backend.err.log')
    $state.backend=$backend.Id
    $state | ConvertTo-Json | Set-Content -LiteralPath $processFile -Encoding utf8
  } finally { foreach($key in $previous.Keys) { [Environment]::SetEnvironmentVariable($key,$previous[$key],'Process') } }
}
$ready=$false
for($i=0;$i -lt 90;$i++) {
  try { $health=Invoke-RestMethod 'http://127.0.0.1:8080/api/system/health' -TimeoutSec 2; if($health.status -eq 'UP'){$ready=$true;break} } catch {}
  if(-not (Get-Process -Id $state.backend -ErrorAction SilentlyContinue)) { throw 'Backend exited; inspect ignored .local/logs/.' }
  Start-Sleep -Milliseconds 500
}
if(-not $ready){throw 'Backend did not become database-ready within the deadline.'}
$vite=Join-Path $paths.Repo 'frontend/node_modules/vite/bin/vite.js'
if(-not (Test-Path -LiteralPath $vite)){throw 'Run npm ci in frontend/ before starting.'}
if(Test-LocalPort 5173){
  if(-not $state.frontend -or -not (Assert-ProjectProcess ([int]$state.frontend) $vite)){throw 'Port 5173 belongs to another process; it will not be stopped.'}
} else {
  $node=(Get-Command node.exe).Source
  $frontend=Start-Process -FilePath $node -ArgumentList @("`"$vite`"",'--host','127.0.0.1','--port','5173','--strictPort') -WorkingDirectory (Join-Path $paths.Repo 'frontend') -WindowStyle Hidden -PassThru -RedirectStandardOutput (Join-Path $logs 'frontend.out.log') -RedirectStandardError (Join-Path $logs 'frontend.err.log')
  $state.frontend=$frontend.Id
  $state | ConvertTo-Json | Set-Content -LiteralPath $processFile -Encoding utf8
}
$frontReady=$false
for($i=0;$i -lt 30;$i++){
  try{$proxy=Invoke-RestMethod 'http://127.0.0.1:5173/api/system/health' -TimeoutSec 2;if($proxy.status -eq 'UP'){$frontReady=$true;break}}catch{}
  Start-Sleep -Milliseconds 300
}
if(-not $frontReady){throw 'Frontend proxy did not become ready.'}
Write-Host 'Development environment ready: http://127.0.0.1:5173 (API 8080, isolated MySQL 3307).'
