param([string]$MavenSettings)
$ErrorActionPreference = 'Stop' 
$repoRoot = Split-Path $PSScriptRoot -Parent
if (-not $MavenSettings) { $MavenSettings = Join-Path $repoRoot 'tools/maven-central-settings.xml' }
$MavenSettings = (Resolve-Path -LiteralPath $MavenSettings).Path
# 三状态环境恢复检查依赖PowerShell7.5新增的空字符串状态；旧版本明确跳过，不冒称通过。
if ($PSVersionTable.PSVersion -ge [version]'7.5') {
  & (Join-Path $PSScriptRoot 'Test-ProcessEnvironmentRestore.ps1')
} else {
  Write-Warning '环境恢复三状态专项未执行：需要PowerShell7.5及以上。'
}
Push-Location (Join-Path $repoRoot 'frontend')
try {
  & npm.cmd ci
  if ($LASTEXITCODE -ne 0) { throw 'npm ci failed' }
  & npm.cmd test
  if ($LASTEXITCODE -ne 0) { throw 'frontend tests failed' }
  & npm.cmd run build
  if ($LASTEXITCODE -ne 0) { throw 'frontend build failed' }
} finally { Pop-Location }
Push-Location (Join-Path $repoRoot 'backend')
try {
  & mvn.cmd -gs $MavenSettings -s $MavenSettings test
  if ($LASTEXITCODE -ne 0) { throw 'backend tests failed' }
} finally { Pop-Location }
