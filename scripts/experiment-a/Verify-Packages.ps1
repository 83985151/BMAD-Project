param([string]$PackageDirectory = (Join-Path $PSScriptRoot '../../docs/testing/experiment-a/packages'))
$ErrorActionPreference = 'Stop'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$expected = '5d9ab2a5d1753efe5d08611cfadea1ee6039f56ff880f423214cdb19cd34ffaa'
$manifest = Get-Content -Raw (Join-Path $PackageDirectory 'shared-manifest.json') | ConvertFrom-Json
if ($manifest.baseline -ne 'b468371b810d51adca5665023e19b035185a9738' -or $manifest.files.Count -ne 34 -or $manifest.fileCount -ne 34 -or $manifest.archiveSha256 -ne $expected) { throw 'Frozen manifest mismatch' }
foreach ($group in @('X','Y')) {
  $path = Join-Path $PackageDirectory "shared-base-$group.zip"
  if ((Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant() -ne $expected) { throw "Archive $group digest mismatch" }
  $zip = [IO.Compression.ZipFile]::OpenRead($path)
  try {
    if ($zip.Entries.Count -ne 34) { throw 'Exact file count mismatch' }
    $seen = [Collections.Generic.HashSet[string]]::new([StringComparer]::Ordinal)
    foreach ($entry in $zip.Entries) {
      $name = $entry.FullName
      if ($name -match '(^/|\\|:|(^|/)\.\.(/|$))' -or -not $seen.Add($name)) { throw 'Unsafe or duplicate archive path' }
      $record = @($manifest.files | Where-Object { $_.path -ceq $name })
      if ($record.Count -ne 1 -or $record[0].bytes -ne $entry.Length) { throw 'Exact whitelist mismatch' }
      $stream = $entry.Open()
      try { $digest = [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData($stream)).ToLowerInvariant() } finally { $stream.Dispose() }
      if ($digest -ne $record[0].sha256) { throw 'File digest mismatch' }
    }
  } finally { $zip.Dispose() }
}
[pscustomobject]@{ verified=$true; fileCount=34; sha256=$expected; experimentExecuted=$false }
