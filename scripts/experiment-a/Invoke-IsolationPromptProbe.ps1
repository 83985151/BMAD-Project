param(
  [Parameter(Mandatory)][string]$TaskHome,
  [Parameter(Mandatory)][string]$Workspace,
  [string]$EvidenceDirectory=(Join-Path $PSScriptRoot '../../docs/verification/B-experiment-a-readiness'),
  [string]$CodexCommand='codex',
  [string[]]$SkillRoots=@()
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot '../Local-Dev.Common.ps1')
$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$probeRunId='prompt-probe-'+[guid]::NewGuid().ToString('N')
$probeRoot=Join-Path $EvidenceDirectory $probeRunId
$taskHome=[IO.Path]::GetFullPath($TaskHome)
$taskCwd=[IO.Path]::GetFullPath($Workspace)
if ($taskHome -eq $taskCwd -or $taskHome.StartsWith($taskCwd+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase) -or $taskCwd.StartsWith($taskHome+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)) { throw 'Home and workspace must be distinct nonnested new directories' }
foreach ($directory in @($taskHome,$taskCwd,$probeRoot)) {
  if (Test-Path -LiteralPath $directory) { throw 'Refusing existing probe directory' }
}
New-Item -ItemType Directory -Path $taskHome,$taskCwd,$probeRoot | Out-Null
if ($PSBoundParameters.ContainsKey('SkillRoots')) {
  foreach ($root in $SkillRoots) { if (-not (Test-Path -LiteralPath $root -PathType Container)) { throw 'Explicit skill root must be an existing directory; pass an actual PowerShell array, not a comma-joined command-line string' } }
}
if ($SkillRoots.Count -eq 0) {
  $profileRoot=[Environment]::GetFolderPath('UserProfile')
  $SkillRoots=@((Join-Path $repoRoot '.agents/skills'),(Join-Path $profileRoot '.agents/skills'),(Join-Path $profileRoot '.codex/skills'))
  if ($env:CODEX_HOME) { $SkillRoots+=@((Join-Path $env:CODEX_HOME 'skills'),(Join-Path $env:CODEX_HOME 'plugins/cache')) }
}
# File-name discovery only. Never read skill contents to build the disable list.
$skillPaths = @($SkillRoots | Where-Object { Test-Path -LiteralPath $_ } | ForEach-Object { & rg --files --hidden -g SKILL.md -- $_; if ($LASTEXITCODE -gt 1) { throw 'Skill metadata discovery failed' } } | Sort-Object -Unique)
$config = @'
project_doc_max_bytes = 0
project_doc_fallback_filenames = []
[features]
memories = false
apps = false
[memories]
use_memories = false
generate_memories = false
[skills]
include_instructions = false
[skills.bundled]
enabled = false
[plugins._default]
enabled = false
'@
foreach ($skillPath in $skillPaths) {
  $quotedPath = ($skillPath -replace '\\', '/') | ConvertTo-Json -Compress
  $config += "`n[[skills.config]]`npath = $quotedPath`nenabled = false`n"
}
Set-Content -LiteralPath (Join-Path $taskHome 'config.toml') -Value $config -Encoding utf8
$environmentSnapshot=@{CODEX_HOME=[Environment]::GetEnvironmentVariable('CODEX_HOME','Process')}
$initialLocation = Get-Location
$privateRawRoot=Join-Path $taskHome 'probe-private'
New-Item -ItemType Directory -Path $privateRawRoot | Out-Null
$probeExit=$null
try {
  $env:CODEX_HOME = $taskHome
  Set-Location -LiteralPath $taskCwd
  $actualVersion=(& $CodexCommand --version | Out-String).Trim()
  & $CodexCommand debug prompt-input 'ISOLATION_PREFLIGHT_ONLY' 1> (Join-Path $privateRawRoot 'prompt-input.raw.json') 2> (Join-Path $privateRawRoot 'prompt-input.stderr.txt')
  $probeExit = $LASTEXITCODE
} catch {
  $probeFailure=$_.Exception.Message
} finally {
  Set-Location -LiteralPath $initialLocation
  Restore-ProcessEnvironmentSnapshot $environmentSnapshot
}
$rawPath = Join-Path $privateRawRoot 'prompt-input.raw.json'
$raw = if (Test-Path -LiteralPath $rawPath) { Get-Content -LiteralPath $rawPath -Raw } else { '' }
$jsonParse = $false
try { if (-not [string]::IsNullOrWhiteSpace($raw)) { $parsed = $raw | ConvertFrom-Json; $jsonParse = $true } } catch {}
$checks = [ordered]@{
  agentsMarker = [bool]($raw -match '(?i)AGENTS\.md instructions|bmad:context|社团活动系统|Verified 2026-10-30')
  skillsCatalogMarker = [bool]($raw -match '(?i)Available skills|bmad-build|bmad-agent|skills_instructions')
  memoryMarker = [bool]($raw -match '(?i)<memory|MEMORY\.md|memory_summary|memory instructions')
  promptCanaryPresent = [bool]($raw -match 'ISOLATION_PREFLIGHT_ONLY')
}
$result = [ordered]@{
  timestampUtc = [DateTime]::UtcNow.ToString('o')
  kind = 'no-model-initial-prompt-probe'
  codexVersion = $actualVersion
  command = 'codex debug prompt-input ISOLATION_PREFLIGHT_ONLY'
  taskSpecificCodexHome = $taskHome
  cwd = $taskCwd
  credentialsCopiedOrRead = $false
  modelCalled = $false
  experimentStarted = $false
  experimentExecuted = $false
  readiness = 'BLOCKED'
  filesystemIsolation = 'NOT_VERIFIED'
  mcpIsolation = 'NOT_VERIFIED'
  safetyPoliciesChanged = $false
  skillDiscovery = 'Filename metadata only; no skill content read'
  exitCode = $probeExit
  failure = $probeFailure
  jsonParsed = $jsonParse
  disabledSkillPathCount = $skillPaths.Count
  checks = $checks
  rawSha256 = if (Test-Path -LiteralPath $rawPath) { (Get-FileHash -LiteralPath $rawPath -Algorithm SHA256).Hash.ToLowerInvariant() } else { $null }
  limitations = @('Only checks initial prompt injection; not filesystem or MCP isolation.', 'No claim that this configuration is a complete Y execution environment.', 'No authentication configured or validated; no credentials copied.')
}
$result | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $probeRoot 'isolation-probe.json') -Encoding utf8
$result | ConvertTo-Json -Depth 8
