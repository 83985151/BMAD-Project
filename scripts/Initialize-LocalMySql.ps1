param([string]$MySqlHome, [int]$Port = 3307)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$paths = Get-LocalDevPaths
$runtimeFile = Join-Path $paths.Db 'runtime.json'
if (Test-Path -LiteralPath $runtimeFile) {
  $existing = Get-Content -LiteralPath $runtimeFile -Raw | ConvertFrom-Json
  if (-not $MySqlHome) { $MySqlHome = $existing.Home }
  if ($Port -ne $existing.Port) { throw 'The existing project database uses a different port; no automatic reconfiguration.' }
}
if (-not $MySqlHome) { throw 'Pass -MySqlHome pointing to an extracted official MySQL 8.4 Windows ZIP directory.' }
$MySqlHome = (Resolve-Path -LiteralPath $MySqlHome).Path
$mysqld = Join-Path $MySqlHome 'bin/mysqld.exe'
if (-not (Test-Path -LiteralPath $mysqld)) { throw 'mysqld.exe not found in MySqlHome.' }
$version = Invoke-PrivateNative -Executable $mysqld -Arguments @('--no-defaults', '--version')
if ($version.ExitCode -ne 0 -or $version.Out -notmatch '8[.]4[.]') { throw 'A runnable MySQL 8.4 server is required.' }
if ($existing -and $existing.Home -ne $MySqlHome) { throw 'This data directory belongs to another binary path; refusing to switch it automatically.' }
foreach ($dir in @($paths.Local, $paths.Db, (Join-Path $paths.Local 'credentials'))) { [void](New-Item -ItemType Directory -Path $dir -Force) }
$data = Join-Path $paths.Db 'data'
$config = Join-Path $paths.Db 'my.ini'
$pidFile = Join-Path $paths.Db 'server.pid'
$rootCredential = Join-Path $paths.Local 'credentials/mysql-root.xml'
$appCredential = Join-Path $paths.Local 'credentials/mysql-app.xml'
$runtime = [pscustomobject]@{ Home = $MySqlHome; Port = $Port; Config = $config; Data = $data; PidFile = $pidFile; RootCredential = $rootCredential; AppCredential = $appCredential }
if (-not (Test-Path -LiteralPath $config)) {
  $baseUnix = $MySqlHome.Replace([char]92,[char]47)
  $dataUnix = $data.Replace([char]92,[char]47)
  $errorUnix = (Join-Path $paths.Db 'server-error.log').Replace([char]92,[char]47)
  $pidUnix = $pidFile.Replace([char]92,[char]47)
  @"
[mysqld]
basedir="$baseUnix"
datadir="$dataUnix"
port=$Port
bind-address=127.0.0.1
mysqlx=OFF
character-set-server=utf8mb4
collation-server=utf8mb4_unicode_ci
default-storage-engine=InnoDB
log-error="$errorUnix"
pid-file="$pidUnix"
"@ | Set-Content -LiteralPath $config -Encoding utf8
}
$temporaryRoot = $null
if (-not (Test-Path -LiteralPath $data)) {
  $initial = Invoke-PrivateNative -Executable $mysqld -Arguments @("--defaults-file=$config", '--initialize', '--console')
  if ($initial.ExitCode -ne 0) { throw 'MySQL initialization failed; existing directories were not removed or reset.' }
  $match = [regex]::Match($initial.Error + "`n" + $initial.Out, 'temporary password is generated for root@localhost:\s*(\S+)')
  if (-not $match.Success) { throw 'Initialization completed without a captured temporary credential; no automatic reset will be attempted.' }
  $temporaryRoot = $match.Groups[1].Value
} elseif (-not (Test-Path -LiteralPath $rootCredential)) {
  throw 'Existing data has no project credential; refusing to reset or initialize it.'
}
if (Test-LocalPort $Port) {
  if (-not (Test-Path -LiteralPath $pidFile)) { throw "Port $Port is used by another process." }
  $serverId = [int](Get-Content -LiteralPath $pidFile -Raw).Trim()
  if (-not (Assert-ProjectProcess $serverId $config)) { throw "Port $Port is not the recorded project server." }
} else {
  # A closed listening port does not mean InnoDB has released its files yet.
  if (Test-Path -LiteralPath $pidFile) {
    $previousServerId = [int](Get-Content -LiteralPath $pidFile -Raw).Trim()
    Wait-ProjectProcessExit $previousServerId $config
  }
  $server = Start-Process -FilePath $mysqld -ArgumentList @("--defaults-file=`"$config`"") -WorkingDirectory $paths.Repo -WindowStyle Hidden -PassThru
  $ready = $false
  for ($i=0; $i -lt 80; $i++) {
    if (Test-LocalPort $Port) { $ready=$true; break }
    if ($server.HasExited) { throw 'Project MySQL exited; inspect the local server error log.' }
    Start-Sleep -Milliseconds 250
  }
  if (-not $ready) { throw 'Project MySQL did not start within the readiness deadline.' }
}
if ($temporaryRoot) {
  $rootPassword = New-LocalPassword
  [void](Invoke-LocalSql $runtime 'root' $temporaryRoot "ALTER USER 'root'@'localhost' IDENTIFIED BY '$rootPassword';" -ExpiredPassword)
  Save-LocalCredential $rootCredential 'root' $rootPassword
  $appPassword = New-LocalPassword
  $sql = "CREATE DATABASE IF NOT EXISTS club_events CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; CREATE USER 'club_dev'@'127.0.0.1' IDENTIFIED BY '$appPassword'; GRANT ALL PRIVILEGES ON club_events.* TO 'club_dev'@'127.0.0.1';"
  [void](Invoke-LocalSql $runtime 'root' $rootPassword $sql)
  Save-LocalCredential $appCredential 'club_dev' $appPassword
  $temporaryRoot=$null; $rootPassword=$null; $appPassword=$null; $sql=$null
}
if (-not (Test-Path -LiteralPath $appCredential)) { throw 'Project application credential is missing; no automatic password reset.' }
[void](Invoke-LocalSql $runtime 'club_dev' (Get-PlainCredential $appCredential) 'SELECT 1;')
$runtime | ConvertTo-Json | Set-Content -LiteralPath $runtimeFile -Encoding utf8
Write-Host "Project MySQL ready on 127.0.0.1:$Port. Credentials are Windows-user encrypted in ignored .local/."
