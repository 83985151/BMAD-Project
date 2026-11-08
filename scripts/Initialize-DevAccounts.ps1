param(
  [switch]$GeneratePasswords,
  [ValidatePattern('^[A-Za-z0-9_-]{1,40}$')][string]$CredentialSet = 'default',
  [switch]$SkipBuild,
  [switch]$Offline,
  [string]$MavenRepository
)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot 'Local-Dev.Common.ps1')
$paths=Get-LocalDevPaths
if(-not $SkipBuild) {
  $settings=Join-Path $paths.Repo 'tools/maven-central-settings.xml'
  $mavenArgs=@('--batch-mode','--no-transfer-progress','-gs',$settings,'-s',$settings,'-DskipTests')
  if($Offline){$mavenArgs+='-o'}
  if($MavenRepository){$mavenArgs+="-Dmaven.repo.local=$MavenRepository"}
  $mavenArgs+='package'
  Push-Location (Join-Path $paths.Repo 'backend')
  try { & mvn.cmd @mavenArgs; if($LASTEXITCODE -ne 0){throw '初始化工具打包失败'} } finally {Pop-Location}
}
$jar=Join-Path $paths.Repo 'backend/target/club-event-api-0.1.0-SNAPSHOT.jar'
if(-not (Test-Path -LiteralPath $jar)){throw '先打包后端，或去掉 -SkipBuild'}
$connection=@{}
$provided=@('DB_URL','DB_USERNAME','DB_PASSWORD' | Where-Object {[Environment]::GetEnvironmentVariable($_,'Process')})
if($provided.Count -gt 0) {
  if($provided.Count -ne 3){throw 'DB_URL、DB_USERNAME、DB_PASSWORD 必须成套提供'}
  foreach($key in @('DB_URL','DB_USERNAME','DB_PASSWORD')){$connection[$key]=[Environment]::GetEnvironmentVariable($key,'Process')}
} else {
  $runtimeFile=Join-Path $paths.Db 'runtime.json'
  if(-not (Test-Path -LiteralPath $runtimeFile)){throw '先按 README 初始化本机数据库；或成套提供三个 DB 环境变量。不会重置原数据。'}
  $runtime=Get-Content -LiteralPath $runtimeFile -Raw | ConvertFrom-Json
  $connection.DB_URL="jdbc:mysql://127.0.0.1:$($runtime.Port)/club_events?connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true"
  $connection.DB_USERNAME='club_dev'
  $connection.DB_PASSWORD=Get-PlainCredential $runtime.AppCredential
}
$folder=Join-Path $paths.Local "credentials/dev-accounts/$CredentialSet"
[void](New-Item -ItemType Directory -Path $folder -Force)
$roles=@('student','manager','admin')
$secrets=@{}
$groupLock=$null
try {
  try {
    $groupLock=[System.IO.File]::Open((Join-Path $folder '.initialize.lock'),[System.IO.FileMode]::OpenOrCreate,[System.IO.FileAccess]::ReadWrite,[System.IO.FileShare]::None)
  } catch [System.IO.IOException] { throw '此凭据组正在初始化，请等待另一进程完成后重试。' }
  foreach($role in $roles) {
    $file=Join-Path $folder "$role.xml"
    if(Test-Path -LiteralPath $file) {
      $secrets[$role]=Get-PlainCredential $file
    } else {
      if($GeneratePasswords) {
        $bytes=[byte[]]::new(24); [System.Security.Cryptography.RandomNumberGenerator]::Fill($bytes)
        $secrets[$role]=[Convert]::ToBase64String($bytes)
      } else {
        $secure=Read-Host "输入 dev_$role 密码（至少12字符、UTF-8不超过72字节）" -AsSecureString
        $secrets[$role]=[System.Net.NetworkCredential]::new('', $secure).Password
      }
      if(([Text.Encoding]::UTF32.GetByteCount($secrets[$role])/4) -lt 12 -or [Text.Encoding]::UTF8.GetByteCount($secrets[$role]) -gt 72){throw '密码不符合开发初始化要求，不输出输入内容'}
      # 先保存本机加密副本；数据库失败后仍能重试，不丢失新随机密码。已有文件从不覆盖。
      Save-LocalCredential $file "dev_$role" $secrets[$role]
    }
  }
  $info=[System.Diagnostics.ProcessStartInfo]::new()
  $info.FileName=(Get-Command java.exe).Source
  $info.UseShellExecute=$false; $info.CreateNoWindow=$true
  $info.RedirectStandardOutput=$true; $info.RedirectStandardError=$true
  foreach($arg in @('-Dloader.main=cn.edu.club.account.InitializeDevelopmentAccounts','-cp',$jar,'org.springframework.boot.loader.launch.PropertiesLauncher')){[void]$info.ArgumentList.Add($arg)}
  foreach($key in $connection.Keys){$info.Environment[$key]=$connection[$key]}
  $info.Environment['DEV_ACCOUNT_SETUP']='true'
  $info.Environment['DEV_STUDENT_PASSWORD']=$secrets.student
  $info.Environment['DEV_MANAGER_PASSWORD']=$secrets.manager
  $info.Environment['DEV_ADMIN_PASSWORD']=$secrets.admin
  $process=[System.Diagnostics.Process]::new(); $process.StartInfo=$info
  try {
    [void]$process.Start()
    $stdout=$process.StandardOutput.ReadToEndAsync(); $stderr=$process.StandardError.ReadToEndAsync()
    if(-not $process.WaitForExit(90000)){$process.Kill(); throw '开发账号初始化超时'}
    # 子进程诊断不原样打印，避免未来JDBC诊断把连接配置或摘要带出。
    [void]$stdout.GetAwaiter().GetResult(); [void]$stderr.GetAwaiter().GetResult()
    if($process.ExitCode -ne 0){throw '账号初始化失败。检查密码要求、数据库连接或已有账号冲突；不会覆盖已有账号。'}
  } finally {$process.Dispose()}
  Write-Host '三类开发账号已准备：dev_student、dev_manager、dev_admin。密码未输出。'
  Write-Host "本机加密凭据：$folder（仅当前Windows用户可读，不上传）"
} finally {
  $secrets.Clear(); $connection.Clear()
  if($groupLock){$groupLock.Dispose()}
  if($info){foreach($key in @('DB_PASSWORD','DEV_STUDENT_PASSWORD','DEV_MANAGER_PASSWORD','DEV_ADMIN_PASSWORD')){[void]$info.Environment.Remove($key)}}
}
