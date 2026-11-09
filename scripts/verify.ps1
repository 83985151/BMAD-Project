param([string]$MavenSettings)
$ErrorActionPreference = 'Stop' 
$repoRoot = Split-Path $PSScriptRoot -Parent
if (-not $MavenSettings) { $MavenSettings = Join-Path $repoRoot 'tools/maven-central-settings.xml' }
$MavenSettings = (Resolve-Path -LiteralPath $MavenSettings).Path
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
