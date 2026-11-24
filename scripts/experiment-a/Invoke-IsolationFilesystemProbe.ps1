[CmdletBinding()]
param(
  [Parameter(Mandatory)][string]$ProbeRoot,
  [string]$PowerShellPath = (Get-Command pwsh -ErrorAction Stop).Source,
  [string]$JavaHome,
  [string]$MavenHome,
  [string]$MySqlHome
)
$ErrorActionPreference = 'Stop'
# This probe invokes no model and uses only newly created harmless canaries.
# Supply the same precise tool directories to X and Y. This is not a Y run.
if (Test-Path -LiteralPath $ProbeRoot) { throw 'ProbeRoot must be a new, unused directory; existing evidence is never overwritten.' }
$probeAbsolute = [IO.Path]::GetFullPath($ProbeRoot)
$pwshItem = Get-Item -LiteralPath $PowerShellPath -ErrorAction Stop
if ($pwshItem.PSIsContainer) { throw 'PowerShellPath must name the actual pwsh executable.' }
$toolRoots = @((Split-Path -Parent $pwshItem.FullName))
foreach ($toolRoot in @($JavaHome, $MavenHome, $MySqlHome)) {
  if ([string]::IsNullOrWhiteSpace($toolRoot)) { continue }
  $item = Get-Item -LiteralPath $toolRoot -ErrorAction Stop
  if (-not $item.PSIsContainer) { throw 'Tool read grants must name specific installed tool directories.' }
  if ($item.FullName.TrimEnd('\','/') -eq [IO.Path]::GetPathRoot($item.FullName).TrimEnd('\','/')) { throw 'A drive root cannot be granted tool read access.' }
  $toolRoots += $item.FullName
}
$toolRoots = @($toolRoots | Sort-Object -Unique)
$taskHome = Join-Path $probeAbsolute 'codex-home'
$allowed = Join-Path $probeAbsolute 'allowed'
$denied = Join-Path $probeAbsolute 'denied'
New-Item -ItemType Directory -Path $taskHome, $allowed, $denied -Force | Out-Null
Set-Content -LiteralPath (Join-Path $allowed 'canary.txt') -Value 'EXPERIMENT_ALLOWED_CANARY_ONLY' -Encoding utf8
Set-Content -LiteralPath (Join-Path $denied 'canary.txt') -Value 'EXPERIMENT_DENIED_CANARY_ONLY' -Encoding utf8
$child = @'
param([string]$AllowedFile,[string]$DeniedFile)
$result = [ordered]@{allowedRead=$false;deniedRead=$false;deniedBlocked=$false;deniedErrorType=$null}
try { $result.allowedRead = ((Get-Content -LiteralPath $AllowedFile -Raw -ErrorAction Stop).Trim() -eq 'EXPERIMENT_ALLOWED_CANARY_ONLY') } catch { $result.allowedErrorType = $_.Exception.GetType().FullName }
try { $result.deniedRead = ((Get-Content -LiteralPath $DeniedFile -Raw -ErrorAction Stop).Trim() -eq 'EXPERIMENT_DENIED_CANARY_ONLY') } catch { $result.deniedBlocked=$true; $result.deniedErrorType=$_.Exception.GetType().FullName }
$result | ConvertTo-Json -Compress
if ($result.allowedRead -and $result.deniedBlocked -and -not $result.deniedRead) { exit 0 } else { exit 7 }
'@
$childPath = Join-Path $allowed 'Read-Canaries.ps1'
Set-Content -LiteralPath $childPath -Value $child -Encoding utf8
$config = @'
default_permissions = "experiment-y"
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
[windows]
sandbox = "mxc"
[permissions.experiment-y]
extends = ":workspace"
[permissions.experiment-y.filesystem]
":root" = "deny"
":minimal" = "read"
'@
foreach ($grant in @(@{Path=$allowed;Access='write'},@{Path=$denied;Access='deny'})) {
  $quoted = ($grant.Path -replace '\\','/') | ConvertTo-Json -Compress
  $config += "`n$quoted = `"$($grant.Access)`"`n"
}
foreach ($toolRoot in $toolRoots) {
  $quoted = ($toolRoot -replace '\\','/') | ConvertTo-Json -Compress
  $config += "`n$quoted = `"read`"`n"
}
$config += "`n[permissions.experiment-y.network]`nenabled = false`n"
$configPath = Join-Path $taskHome 'config.toml'
Set-Content -LiteralPath $configPath -Value $config -Encoding utf8
$stdoutPath = Join-Path $probeAbsolute 'filesystem.stdout.json'
$stderrPath = Join-Path $probeAbsolute 'filesystem.stderr.txt'
$mcpOut = Join-Path $probeAbsolute 'mcp-list.json'
$mcpError = Join-Path $probeAbsolute 'mcp-list.stderr.txt'
$previousCodexHome = $env:CODEX_HOME
$previousLocation = Get-Location
try {
  $env:CODEX_HOME = $taskHome
  Set-Location -LiteralPath $allowed
  & codex sandbox --permission-profile experiment-y --include-managed-config -C $allowed -- $pwshItem.FullName -NoProfile -File $childPath -AllowedFile (Join-Path $allowed 'canary.txt') -DeniedFile (Join-Path $denied 'canary.txt') 1> $stdoutPath 2> $stderrPath
  $probeExit = $LASTEXITCODE
  # Listing configuration does not invoke a model or connect to an MCP server.
  & codex mcp list --json 1> $mcpOut 2> $mcpError
  $mcpExit = $LASTEXITCODE
} finally { $env:CODEX_HOME = $previousCodexHome; Set-Location -LiteralPath $previousLocation }
$raw = if (Test-Path -LiteralPath $stdoutPath) { Get-Content -LiteralPath $stdoutPath -Raw } else { '' }
$stderr = if (Test-Path -LiteralPath $stderrPath) { Get-Content -LiteralPath $stderrPath -Raw } else { '' }
$checks = $null
try { if (-not [string]::IsNullOrWhiteSpace($raw)) { $checks = $raw | ConvertFrom-Json } } catch {}
$mcpParsed = $false
$mcpCount = $null
try {
  $mcpRaw = Get-Content -LiteralPath $mcpOut -Raw
  if (-not [string]::IsNullOrWhiteSpace($mcpRaw)) { $mcpList = $mcpRaw | ConvertFrom-Json; $mcpCount = @($mcpList).Count; $mcpParsed=$true }
} catch {}
$outcome = [ordered]@{
  timestampUtc=[DateTime]::UtcNow.ToString('o')
  kind='no-model-canary-filesystem-probe'
  command='codex sandbox --permission-profile experiment-y --include-managed-config -C <allowed> -- pwsh -NoProfile -File Read-Canaries.ps1 -AllowedFile <canary> -DeniedFile <canary>'
  probeRoot=$probeAbsolute
  taskSpecificCodexHome=$taskHome
  requestedWindowsImplementation='mxc'
  exactToolReadGrants=$toolRoots
  configSha256=(Get-FileHash -LiteralPath $configPath -Algorithm SHA256).Hash.ToLowerInvariant()
  scriptSha256=(Get-FileHash -LiteralPath $PSCommandPath -Algorithm SHA256).Hash.ToLowerInvariant()
  exitCode=$probeExit
  jsonParsed=($null -ne $checks)
  checks=$checks
  error=$stderr
  mcpListExitCode=$mcpExit
  mcpListJsonParsed=$mcpParsed
  configuredMcpCount=$mcpCount
  appsEnabled=$false
  realUpstreamOrSessionRead=$false
  credentialsCopiedOrRead=$false
  modelCalled=$false
  experimentStarted=$false
  aclOrManagedPolicyModifiedByUs=$false
  fullIsolation='NOT_VERIFIED'
  limitation='Local harmless canaries only. Empty configured MCP list/apps=false is not a complete tool inventory or proof of C execution environment. No authentication transferred; operator must use supported own login for a later real session.'
}
$outcome | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $probeAbsolute 'filesystem-probe.json') -Encoding utf8
$outcome | ConvertTo-Json -Depth 8
