function Get-LocalDevPaths {
  $repo = Split-Path $PSScriptRoot -Parent
  [pscustomobject]@{ Repo = $repo; Local = (Join-Path $repo '.local'); Db = (Join-Path $repo '.local/mysql') }
}

function Test-LocalPort([int]$Port) {
  $client = [System.Net.Sockets.TcpClient]::new()
  try {
    $task = $client.ConnectAsync('127.0.0.1', $Port)
    if (-not $task.Wait(250)) { return $false }
    return $client.Connected
  } catch { return $false } finally { $client.Dispose() }
}

function Invoke-PrivateNative {
  param([string]$Executable, [string[]]$Arguments, [string]$InputText = '', [string]$Password = '')
  $info = [System.Diagnostics.ProcessStartInfo]::new()
  $info.FileName = $Executable
  $info.UseShellExecute = $false
  $info.CreateNoWindow = $true
  $info.RedirectStandardInput = $true
  $info.RedirectStandardOutput = $true
  $info.RedirectStandardError = $true
  foreach ($arg in $Arguments) { $info.ArgumentList.Add($arg) }
  if ($Password) { $info.Environment['MYSQL_PWD'] = $Password }
  $process = [System.Diagnostics.Process]::new()
  $process.StartInfo = $info
  [void]$process.Start()
  $stdout = $process.StandardOutput.ReadToEndAsync()
  $stderr = $process.StandardError.ReadToEndAsync()
  if ($InputText) { $process.StandardInput.Write($InputText) }
  $process.StandardInput.Close()
  if (-not $process.WaitForExit(90000)) { $process.Kill(); throw 'Private native command timed out.' }
  $result = [pscustomobject]@{ ExitCode = $process.ExitCode; Out = $stdout.GetAwaiter().GetResult(); Error = $stderr.GetAwaiter().GetResult() }
  $process.Dispose()
  return $result
}

function Get-PlainCredential([string]$Path) {
  $credential = Import-Clixml -LiteralPath $Path
  return $credential.GetNetworkCredential().Password
}

function Save-LocalCredential([string]$Path, [string]$UserName, [string]$Password) {
  $secure = ConvertTo-SecureString $Password -AsPlainText -Force
  [pscredential]::new($UserName, $secure) | Export-Clixml -LiteralPath $Path
}

function New-LocalPassword {
  $bytes = [byte[]]::new(32)
  [System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
  return [Convert]::ToHexString($bytes)
}

function Invoke-LocalSql {
  param([object]$Runtime, [string]$UserName, [string]$Password, [string]$Sql, [switch]$ExpiredPassword)
  $arguments = @('--no-defaults', '--protocol=TCP', '--host=127.0.0.1', "--port=$($Runtime.Port)", "--user=$UserName", '--batch', '--skip-column-names')
  if ($ExpiredPassword) { $arguments += '--connect-expired-password' }
  $answer = Invoke-PrivateNative -Executable (Join-Path $Runtime.Home 'bin/mysql.exe') -Arguments $arguments -InputText $Sql -Password $Password
  if ($answer.ExitCode -ne 0) { throw "MySQL command failed (exit $($answer.ExitCode)); SQL and credential-bearing diagnostics suppressed." }
  return $answer.Out.Trim()
}

function Assert-ProjectProcess([int]$ProcessId, [string]$ExpectedFragment) {
  $process = Get-CimInstance Win32_Process -Filter "ProcessId=$ProcessId" -ErrorAction SilentlyContinue
  if (-not $process) { return $false }
  if (-not $process.CommandLine -or $process.CommandLine.IndexOf($ExpectedFragment, [StringComparison]::OrdinalIgnoreCase) -lt 0) {
    throw "PID $ProcessId no longer belongs to this project; refusing to manage it."
  }
  return $true
}

function Wait-ProjectProcessExit([int]$ProcessId, [string]$ExpectedFragment) {
  if (Assert-ProjectProcess $ProcessId $ExpectedFragment) {
    $process = Get-Process -Id $ProcessId -ErrorAction SilentlyContinue
    if ($process -and -not $process.WaitForExit(30000)) {
      throw "Project process $ProcessId is still shutting down; refusing to start another instance."
    }
  }
}
