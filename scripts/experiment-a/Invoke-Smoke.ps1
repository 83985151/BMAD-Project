param(
  [Parameter(Mandatory)][string]$JavaHome,
  [Parameter(Mandatory)][string]$Maven,
  [Parameter(Mandatory)][string]$MySqlHome,
  [string]$EvidenceDirectory = (Join-Path $PSScriptRoot '../../docs/verification/B-experiment-a-readiness'),
  [string]$PackageDirectory = (Join-Path $PSScriptRoot '../../docs/testing/experiment-a/packages'),
  [ValidateSet('None','AfterDatabase','AfterBuild','AfterFixture')][string]$FailurePoint='None',
  [string]$CandidateDirectory,
  [ValidateSet('X','Y')][string]$EvaluationGroup,
  [string]$PythonCommand='python',
  [ValidateRange(1,7200)][int]$BuildTimeoutSeconds=300
)
$ErrorActionPreference='Stop'
. (Join-Path $PSScriptRoot '../Local-Dev.Common.ps1')
. (Join-Path $PSScriptRoot 'Fixtures.ps1')
$repo = (Resolve-Path (Join-Path $PSScriptRoot '../..')).Path
$runId = 'experiment-a-' + [guid]::NewGuid().ToString('N')
$runRoot = Join-Path $repo ".local/$runId"
$report = [ordered]@{ runId=$runId; startedAt=[datetime]::UtcNow.ToString('o'); experimentExecuted=$false; readiness='BLOCKED'; checks=[ordered]@{}; cleanup=[ordered]@{} }
$held = [Collections.Generic.List[Diagnostics.Process]]::new()
New-Item -ItemType Directory -Force -Path $EvidenceDirectory | Out-Null
$evidenceRun = Join-Path $EvidenceDirectory $runId
New-Item -ItemType Directory -Path $evidenceRun | Out-Null
$snapshot=@{}; foreach ($key in @('JAVA_HOME','PATH','TEMP','TMP')) { $snapshot[$key]=[Environment]::GetEnvironmentVariable($key,'Process') }
function New-BlockedCandidateEvaluation([string]$Group,[string]$Stage) {
  # Same frozen ten cases as evaluate.py; the recording test guards this list against drift.
  $expectations=@('Anonymous GET returns 401', 'Student GET returns 403', 'Club manager GET returns 403', 'Administrator reads 30 rows spanning clubs/events', 'Every allowed enum returns its matching rows', 'Default page contains 20 stable ascending IDs and correct cursor', 'All tested page sizes/filters have no missing/duplicate IDs and correct cursors', 'Valid unmatched query returns an empty successful page', 'Invalid enum/cursor/size returns field-identifiable 400', 'Required values/string IDs/UTC milliseconds are correct; no sensitive fields, privilege escalation or database changes')
  $reason="Acceptance did not run: prerequisite/evaluator blocked at $Stage; see sanitized smoke-result.json and retained build/process evidence. NOT_RUN cannot pass or be scored."
  $cases=@(for($index=0;$index -lt 10;$index++) {
    [ordered]@{id=$index+1;expected=$expectations[$index];status='NOT_RUN';passed=$false;scoreable=$false;reason=$reason;actual=@{outcome='NOT_RUN';summary=$reason;httpObservationCount=0};observations=@()}
  })
  return [ordered]@{group=$Group;experimentExecuted=$false;evaluationOnly=$true;recordedAt=[datetime]::UtcNow.ToString('o');denominator=10;passed=0;executed=0;notRun=10;scoreable=$false;blockingStage=$Stage;reason=$reason;firstRoundRule='Common X/Y rule: retain all ten cases; prerequisite/evaluator failure is NOT_RUN, never a passing case or an acceptance-rate claim; elapsed time and any rework remain governed by the frozen plan.';cases=$cases}
}
function Save-BlockedCandidateEvaluation([Collections.IDictionary]$Report,[string]$Group,[string]$Stage,[string]$Path) {
  New-BlockedCandidateEvaluation $Group $Stage | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath $Path
  $Report.candidateEvaluation='NOT_RUN'; $Report.candidateEvaluationRecord='candidate-evaluation.json'
  $Report.candidatePassed=0; $Report.candidateScoreable=$false; $Report.candidateBlockingStage=$Stage
}
function Promote-CandidateEvaluation([string]$AttemptPath,[string]$Destination,[string]$Group) {
  # Validate before replacing the conservative NOT_RUN record; retain the attempt even on rejection.
  $score=Get-Content -Raw -LiteralPath $AttemptPath | ConvertFrom-Json
  if ($score.group -cne $Group -or ($score.denominator -isnot [long] -and $score.denominator -isnot [int]) -or $score.denominator -ne 10 -or $score.cases -isnot [array] -or $score.cases.Count -ne 10) {throw 'Invalid candidate group, denominator or case inventory'}
  if ($score.experimentExecuted -isnot [bool] -or $score.experimentExecuted -or $score.evaluationOnly -isnot [bool] -or -not $score.evaluationOnly) {throw 'Invalid candidate evaluation scope'}
  if (($score.passed -isnot [long] -and $score.passed -isnot [int]) -or $score.passed -lt 0 -or $score.passed -gt 10) {throw 'Invalid candidate total'}
  $expected=(New-BlockedCandidateEvaluation $Group 'VALIDATION').cases
  $ids=[Collections.Generic.HashSet[int]]::new(); $passed=0
  foreach ($case in $score.cases) {
    if (($case.id -isnot [long] -and $case.id -isnot [int]) -or $case.id -lt 1 -or $case.id -gt 10 -or -not $ids.Add([int]$case.id)) {throw 'Candidate case IDs must be unique integers 1 through 10'}
    if ($case.passed -isnot [bool] -or $case.expected -cne $expected[$case.id-1].expected) {throw 'Invalid candidate passed flag or frozen expectation'}
    $outcome=if ($case.passed) {'PASSED'} else {'FAILED'}
    if ($case.actual.outcome -cne $outcome) {throw 'Candidate outcome contradicts passed flag or did not execute'}
    if ($case.passed) {$passed++}
  }
  if ($passed -ne $score.passed) {throw 'Candidate total does not equal case results'}
  Copy-Item -LiteralPath $AttemptPath -Destination $Destination
  return $score
}
function Free-Port {
  $listener=[Net.Sockets.TcpListener]::new([Net.IPAddress]::Loopback,0)
  $listener.Start(); try { return $listener.LocalEndpoint.Port } finally { $listener.Stop() }
}
function Start-Owned([string]$Executable,[string[]]$Arguments,[hashtable]$Variables=@{},[string]$WorkingDirectory='') {
  $info=[Diagnostics.ProcessStartInfo]::new(); $info.FileName=$Executable; $info.UseShellExecute=$false; $info.CreateNoWindow=$true
  $info.RedirectStandardOutput=$true; $info.RedirectStandardError=$true
  if ($WorkingDirectory) { $info.WorkingDirectory=$WorkingDirectory }
  foreach ($arg in $Arguments) { $info.ArgumentList.Add($arg) }
  foreach ($key in $Variables.Keys) { $info.Environment[$key]=$Variables[$key] }
  $p=[Diagnostics.Process]::new(); $p.StartInfo=$info; [void]$p.Start(); $held.Add($p)
  # Drain concurrently. Logs stay private until sanitized, preventing pipe deadlocks.
  $p | Add-Member NoteProperty OutputTask ($p.StandardOutput.ReadToEndAsync())
  $p | Add-Member NoteProperty ErrorTask ($p.StandardError.ReadToEndAsync())
  return $p
}
function Assert-InputHashes([string]$Root,[object[]]$Records) {
  $known=@($Records | ForEach-Object {$_.path.Replace('\','/')})
  foreach ($file in @(Get-ChildItem -LiteralPath $Root -Recurse -File -Force)) {
    $relative=[IO.Path]::GetRelativePath($Root,$file.FullName).Replace('\','/')
    if (($relative -split '/') | Where-Object {$_ -in @('target','.git','.local')}) {continue}
    if ($relative -notin $known) {throw 'Build introduced untracked input; run evidence cannot be trusted'}
  }
  foreach ($record in $Records) {
    $inputFile=Join-Path $Root $record.path
    if (-not (Test-Path -LiteralPath $inputFile -PathType Leaf) -or (Get-FileHash -LiteralPath $inputFile -Algorithm SHA256).Hash.ToLowerInvariant() -ne $record.sha256) { throw 'Build input changed; run evidence cannot be trusted' }
  }
}
function Assert-FrozenMigrations([string]$Frozen,[string]$Candidate) {
  $relative='backend/src/main/resources/db/migration'
  $original=@(Get-ChildItem -LiteralPath (Join-Path $Frozen $relative) -File -Recurse)
  $proposed=@(Get-ChildItem -LiteralPath (Join-Path $Candidate $relative) -File -Recurse)
  if ($original.Count -ne 9 -or $proposed.Count -ne 9) { throw 'Frozen task forbids adding/removing migrations' }
  foreach ($file in $original) {
    $name=[IO.Path]::GetRelativePath((Join-Path $Frozen $relative),$file.FullName)
    $other=Join-Path (Join-Path $Candidate $relative) $name
    if (-not (Test-Path -LiteralPath $other -PathType Leaf) -or (Get-FileHash -LiteralPath $file.FullName).Hash -ne (Get-FileHash -LiteralPath $other).Hash) { throw 'Frozen migration byte mismatch' }
  }
}
function Read-SurefireSummary([string]$Backend) {
  $summary=@{suites=0;tests=0;failures=0;errors=0;skipped=0;reports=@();role='Common code review evidence only; not additional acceptance cases'}
  foreach ($file in @(Get-ChildItem -Path (Join-Path $Backend 'target/surefire-reports/TEST-*.xml') -File -ErrorAction SilentlyContinue)) {
    [xml]$xml=Get-Content -LiteralPath $file.FullName -Raw
    $suite=$xml.testsuite
    if (-not $suite) { throw 'Unrecognized Surefire report' }
    $summary.suites++
    foreach ($field in @('tests','failures','errors','skipped')) { $summary[$field]+=[int]$suite.GetAttribute($field) }
    $summary.reports+=@{sha256=(Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
  }
  return $summary
}
function Native-Checked([string]$Executable,[string[]]$Arguments,[string]$InputText='') {
  $r=Invoke-PrivateNative -Executable $Executable -Arguments $Arguments -InputText $InputText
  if ($r.ExitCode -ne 0) { throw "Preparation command failed: $([IO.Path]::GetFileName($Executable)), exit $($r.ExitCode)" }
  return $r.Out
}
function Wait-OwnedProcess([Diagnostics.Process]$Process,[int]$TimeoutSeconds) {
  if ($Process.WaitForExit($TimeoutSeconds*1000)) { return $true }
  $Process.Kill($true)
  if (-not $Process.WaitForExit(30000)) { throw 'Owned process failed to exit after timeout' }
  return $false
}
function Copy-CandidateInputs([string]$Candidate,[string]$Destination) {
  $candidateRoot=(Resolve-Path -LiteralPath $Candidate).Path
  if ((Get-Item -LiteralPath $candidateRoot).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Candidate root reparse point rejected' }
  if (Test-Path -LiteralPath $Destination) { throw 'Candidate destination must be new' }
  $records=[Collections.Generic.List[object]]::new()
  foreach ($area in @('backend','tools')) {
    $areaRoot=Join-Path $candidateRoot $area
    if (-not (Test-Path -LiteralPath $areaRoot -PathType Container)) { throw "Missing candidate $area inputs" }
    $entries=@(Get-Item -LiteralPath $areaRoot -Force)+@(Get-ChildItem -LiteralPath $areaRoot -Recurse -Force)
    foreach ($entry in $entries) {
      if ($entry.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'Candidate reparse point rejected' }
      if ($entry.PSIsContainer) { continue }
      $relative=[IO.Path]::GetRelativePath($candidateRoot,$entry.FullName)
      if (($relative -split '[/\\]') | Where-Object { $_ -in @('target','.git','.local') }) { continue }
      $output=Join-Path $Destination $relative
      [void][IO.Directory]::CreateDirectory((Split-Path $output -Parent))
      [IO.File]::Copy($entry.FullName,$output,$false)
      $records.Add(@{path=$relative.Replace('\','/');bytes=(Get-Item -LiteralPath $output).Length;sha256=(Get-FileHash -LiteralPath $output -Algorithm SHA256).Hash.ToLowerInvariant()})
    }
  }
  if (-not (Test-Path -LiteralPath (Join-Path $Destination 'backend/pom.xml')) -or -not (Test-Path -LiteralPath (Join-Path $Destination 'tools/maven-central-settings.xml'))) { throw 'Candidate build inputs incomplete' }
  return $records.ToArray()
}
$candidateStage='PACKAGE_VERIFICATION'
$evaluationPath=Join-Path $evidenceRun 'candidate-evaluation.json'
if ($CandidateDirectory) {
  Save-BlockedCandidateEvaluation $report $EvaluationGroup $candidateStage $evaluationPath
}
try {
  $toolFiles=@($PSCommandPath,(Join-Path $PSScriptRoot 'Fixtures.ps1'),(Join-Path $PSScriptRoot 'Fixture.java'),(Join-Path $PSScriptRoot 'evaluate.py'),(Join-Path $PSScriptRoot 'Verify-Packages.ps1'),(Join-Path $PSScriptRoot '../Local-Dev.Common.ps1'))
  $toolHashes=@($toolFiles | ForEach-Object { @{path=[IO.Path]::GetRelativePath($repo,$_) ;sha256=(Get-FileHash -LiteralPath $_ -Algorithm SHA256).Hash.ToLowerInvariant()} })
  $gitHead=$null; $gitDirty=$null
  if (Get-Command git -ErrorAction SilentlyContinue) {
    $gitHead=(& git -C $repo rev-parse HEAD 2>$null | Out-String).Trim()
    $gitDirty=[bool](& git -C $repo status --porcelain --untracked-files=all 2>$null)
  }
  $report.toolVersion=@{gitHead=$gitHead;dirty=$gitDirty;authoritative='Actual entry/source SHA256; HEAD is repository context, not the version of uncommitted scripts';files=$toolHashes}
  $report.checks.packages = & (Join-Path $PSScriptRoot 'Verify-Packages.ps1') -PackageDirectory $PackageDirectory
  if ([bool]$CandidateDirectory -ne [bool]$EvaluationGroup) { throw 'CandidateDirectory and EvaluationGroup must be supplied together' }
  $report.mode=if ($CandidateDirectory) {'B-private-candidate-evaluation'} else {'frozen-base-smoke'}
  $report.candidateEvaluation='NOT_RUN'
  if (Test-Path -LiteralPath $runRoot) { throw 'Refusing existing directory' }
  New-Item -ItemType Directory -Path $runRoot | Out-Null
  Set-Content -LiteralPath (Join-Path $runRoot '.experiment-owner') -Value $runId
  # Java's PipeImpl uses Unix-domain sockets: keep its temporary path short.
  # A new random directory only; retain it rather than deleting any existing content.
  $tempRoot=Join-Path $repo ('.local/t-'+[guid]::NewGuid().ToString('N').Substring(0,8))
  if (Test-Path -LiteralPath $tempRoot) { throw 'Refusing existing temporary directory' }
  New-Item -ItemType Directory -Path $tempRoot | Out-Null
  $env:TEMP=$tempRoot; $env:TMP=$tempRoot
  $report.tempStrategy=@{scope='Process and inherited child processes only';path=$tempRoot;createdNew=$true;retained=$true;reason='Short path for Java PipeImpl Unix-domain sockets'}
  $data=Join-Path $runRoot 'data'; $source=Join-Path $runRoot 'source'
  [IO.Compression.ZipFile]::ExtractToDirectory((Join-Path $PackageDirectory 'shared-base-X.zip'),$source)
  $frozenSource=$source
  $buildInputHashes=@((Get-Content -Raw -LiteralPath (Join-Path $PackageDirectory 'shared-manifest.json') | ConvertFrom-Json).files)
  if ($CandidateDirectory) {
    $candidateStage='CANDIDATE_INPUT_VALIDATION'
    $candidateSource=Join-Path $runRoot 'candidate-input'
    $inputHashes=Copy-CandidateInputs $CandidateDirectory $candidateSource
    $inputHashes | ConvertTo-Json -Depth 5 | Set-Content -LiteralPath (Join-Path $evidenceRun 'candidate-input-hashes.json')
    $report.candidateInputManifest='candidate-input-hashes.json'; $report.evaluationGroup=$EvaluationGroup
    Assert-FrozenMigrations $frozenSource $candidateSource
    $report.checks.frozenMigrationBytes=$true
    $buildInputHashes=$inputHashes
    $source=$candidateSource
  }
  $candidateStage='DATABASE_PREPARATION'
  $dbPort=Free-Port; $httpPort=Free-Port
  if ($dbPort -eq $httpPort) { throw 'Port allocation collision' }
  $report.dbPort=$dbPort; $report.httpPort=$httpPort
  $mysql=Join-Path $MySqlHome 'bin/mysqld.exe'
  $null=Native-Checked $mysql @('--no-defaults','--initialize-insecure',"--basedir=$MySqlHome","--datadir=$data")
  $db=Start-Owned $mysql @('--no-defaults',"--basedir=$MySqlHome","--datadir=$data",'--bind-address=127.0.0.1',"--port=$dbPort",'--mysqlx=OFF','--skip-log-bin','--console')
  $runtime=[pscustomobject]@{Home=$MySqlHome;Port=$dbPort}
  for ($n=0; $n -lt 120 -and -not (Test-LocalPort $dbPort); $n++) { if ($db.HasExited) { throw 'Owned MySQL exited' }; Start-Sleep -Milliseconds 500 }
  if (-not (Test-LocalPort $dbPort)) { throw 'Owned MySQL startup timeout' }
  if ($db.HasExited) { throw 'Owned MySQL exited before identity check' }
  $actualData=Invoke-LocalSql $runtime root '' 'SELECT @@datadir;'
  if ([IO.Path]::GetFullPath($actualData.TrimEnd('/','\')) -ne [IO.Path]::GetFullPath($data) -or $db.HasExited) { throw 'MySQL datadir identity mismatch; refusing writes' }
  $report.checks.datadirOwnership=$true
  $password=New-LocalPassword
  $null=Invoke-LocalSql $runtime root '' "ALTER USER 'root'@'localhost' IDENTIFIED BY '$password'; CREATE DATABASE experiment_a CHARACTER SET utf8mb4; CREATE USER 'experiment_app'@'127.0.0.1' IDENTIFIED BY '$password'; GRANT ALL ON experiment_a.* TO 'experiment_app'@'127.0.0.1';"
  if ($FailurePoint -eq 'AfterDatabase') { throw 'Injected AfterDatabase failure' }
  $env:JAVA_HOME=$JavaHome; $env:PATH=(Join-Path $JavaHome 'bin')+';'+$env:PATH
  $settings=Join-Path $source 'tools/maven-central-settings.xml'
  $buildLog=Join-Path $runRoot 'build.log'
  $backend=Join-Path $source 'backend'
  $mavenHome=Split-Path (Split-Path (Resolve-Path -LiteralPath $Maven).Path -Parent) -Parent
  $launcher=@(Get-ChildItem -LiteralPath (Join-Path $mavenHome 'boot') -Filter 'plexus-classworlds-*.jar' -File)
  if ($launcher.Count -ne 1) { throw 'Selected Maven launcher not found' }
  $buildArguments=@('-classpath',$launcher[0].FullName,"-Dclassworlds.conf=$mavenHome/bin/m2.conf","-Dmaven.home=$mavenHome","-Dmaven.multiModuleProjectDirectory=$backend",'org.codehaus.plexus.classworlds.launcher.Launcher','-gs',$settings,'-s',$settings,'clean','package')
  if ($CandidateDirectory) { $buildArguments+=@('-DskipTests=false','-Dmaven.test.skip=false') } else { $buildArguments+='-DskipTests' }
  $candidateStage='BUILD_AND_TEST'
  $buildProcess=Start-Owned (Join-Path $JavaHome 'bin/java.exe') $buildArguments @{DB_URL="jdbc:mysql://127.0.0.1:$dbPort/experiment_a?serverTimezone=UTC";DB_USERNAME='experiment_app';DB_PASSWORD=$password} $backend
  $report.buildTimeoutSeconds=$BuildTimeoutSeconds
  $finished=Wait-OwnedProcess $buildProcess $BuildTimeoutSeconds
  if (-not $buildProcess.OutputTask.Wait(5000) -or -not $buildProcess.ErrorTask.Wait(5000)) {throw 'Owned Maven output drain timed out'}
  $buildOutput=$buildProcess.OutputTask.GetAwaiter().GetResult()+$buildProcess.ErrorTask.GetAwaiter().GetResult()
  Set-Content -LiteralPath $buildLog -Value $buildOutput.Replace($password,'[REDACTED]')
  if ($CandidateDirectory) { $report.candidateTests=Read-SurefireSummary $backend }
  Assert-InputHashes $source $buildInputHashes
  $report.checks.buildInputsUnchanged=$true
  if ($CandidateDirectory) { Assert-FrozenMigrations $frozenSource $source }
  if (-not $finished) { $candidateStage='BUILD_TIMEOUT'; throw 'Owned Maven build timed out; only its process tree stopped' }
  if ($buildProcess.ExitCode -ne 0) {
    $candidateStage=if ($report.candidateTests -and ($report.candidateTests.failures -gt 0 -or $report.candidateTests.errors -gt 0)) {'CANDIDATE_TEST_FAILURE'} else {'BUILD_FAILURE'}
    throw 'Build or candidate tests failed; inspect private build log and Surefire counts'
  }
  if ($CandidateDirectory) {
    if ($db.HasExited) {throw 'Owned MySQL exited before evaluation database reset'}
    $actualData=Invoke-LocalSql $runtime root $password 'SELECT @@datadir;'
    if ([IO.Path]::GetFullPath($actualData.TrimEnd('/','\')) -ne [IO.Path]::GetFullPath($data) -or $db.HasExited) {throw 'MySQL ownership mismatch before evaluation reset'}
    $null=Invoke-LocalSql $runtime root $password 'DROP DATABASE experiment_a; CREATE DATABASE experiment_a CHARACTER SET utf8mb4;'
    $report.checks.candidateTestDatabaseReset=$true
  }
  $candidateStage='APPLICATION_STARTUP'
  $report.checks.build=$true
  if ($FailurePoint -eq 'AfterBuild') { throw 'Injected AfterBuild failure' }
  $jar=@(Get-ChildItem (Join-Path $source 'backend/target/*.jar'))[0].FullName
  $libs=Join-Path $runRoot 'jar'; [IO.Compression.ZipFile]::ExtractToDirectory($jar,$libs)
  $java=Join-Path $JavaHome 'bin/java.exe'
  $app=Start-Owned $java @('-jar',$jar,"--server.port=$httpPort") @{ DB_URL="jdbc:mysql://127.0.0.1:$dbPort/experiment_a?serverTimezone=UTC"; DB_USERNAME='experiment_app'; DB_PASSWORD=$password }
  $base="http://127.0.0.1:$httpPort"
  for ($n=0; $n -lt 120; $n++) {
    if ($app.HasExited) { throw 'Owned Boot process exited' }
    try { $health=Invoke-RestMethod "$base/api/system/health" -TimeoutSec 2; if ($health.status -eq 'UP') { break } } catch { }
    Start-Sleep -Milliseconds 500
  }
  if ($health.status -ne 'UP') { throw 'Health startup timeout' }; $report.checks.health=$health
  $migrations=Invoke-LocalSql $runtime root $password 'SELECT GROUP_CONCAT(version ORDER BY installed_rank) FROM experiment_a.flyway_schema_history WHERE success=1 AND version IS NOT NULL;'
  if ($migrations -ne '1,2,3,4,5,6,7,8,9') { throw 'Expected nine successful migrations' }; $report.checks.migrations=$migrations
  $candidateStage='FIXTURE_PREPARATION'
  $hash=Native-Checked $java @('--class-path',(Join-Path $libs 'BOOT-INF/lib/*'),(Join-Path $PSScriptRoot 'Fixture.java')) $password
  $fixture=New-ExperimentFixtureSql $hash.Trim()
  $null=Invoke-LocalSql $runtime root $password ("USE experiment_a;`n"+$fixture)
  $counts=Invoke-LocalSql $runtime root $password 'SELECT (SELECT COUNT(*) FROM experiment_a.club_event),(SELECT COUNT(*) FROM experiment_a.event_review_history);'
  if ($counts -ne "30`t30") { throw 'Fixture counts mismatch' }; $report.checks.fixtureCounts=@{X=30;Y=30}
  $selfCheckPath=Join-Path $evidenceRun 'fixture-snapshot-check.json'
  $selfCheck=Start-Owned $PythonCommand @((Join-Path $PSScriptRoot 'evaluate.py'),'--preparation-self-check','--mysql',(Join-Path $MySqlHome 'bin/mysql.exe'),'--db-port',"$dbPort",'--ownership-directory',$runRoot,'--output',$selfCheckPath) @{EXPERIMENT_A_DB_PASSWORD=$password}
  if (-not $selfCheck.WaitForExit(120000)) { throw 'Fixture/snapshot self-check timed out' }
  if ($selfCheck.ExitCode -ne 0 -or -not (Test-Path -LiteralPath $selfCheckPath)) { throw 'Real fixture/snapshot self-check failed' }
  $report.checks.realFixtureAndSnapshot=Get-Content -Raw -LiteralPath $selfCheckPath | ConvertFrom-Json
  if ($FailurePoint -eq 'AfterFixture') { throw 'Injected AfterFixture failure' }
  $candidateStage='AUTHENTICATION_PREPARATION'
  $roles=@()
  $csrfSession=[Microsoft.PowerShell.Commands.WebRequestSession]::new()
  $csrf=Invoke-RestMethod "$base/api/auth/csrf" -WebSession $csrfSession
  $loginBody=@{username='exp_ADMIN';password=$password}|ConvertTo-Json
  $csrfNegative=@()
  foreach ($headers in @(@{},@{'X-CSRF-TOKEN'='INVALID_PREPARATION_TOKEN'})) {
    $response=Invoke-WebRequest "$base/api/auth/login" -Method Post -WebSession $csrfSession -Headers $headers -ContentType 'application/json' -Body $loginBody -SkipHttpErrorCheck
    if ($response.StatusCode -ne 403) { throw 'Missing/invalid CSRF was not rejected' }
    $csrfNegative+=[int]$response.StatusCode
  }
  $report.checks.csrfRejectedMissingAndInvalid=$csrfNegative
  foreach ($role in @('ADMIN','STUDENT','CLUB_MANAGER')) {
    $session=[Microsoft.PowerShell.Commands.WebRequestSession]::new()
    $csrf=Invoke-RestMethod "$base/api/auth/csrf" -WebSession $session
    $answer=Invoke-RestMethod "$base/api/auth/login" -Method Post -WebSession $session -Headers @{'X-CSRF-TOKEN'=$csrf.token} -ContentType 'application/json' -Body (@{username="exp_$role";password=$password}|ConvertTo-Json)
    $me=Invoke-RestMethod "$base/api/auth/me" -WebSession $session
    if ($me.role -ne $role) { throw 'Role authentication mismatch' }; $roles+=$role
  }
  $report.checks.authentication=$roles
  if ($CandidateDirectory) {
    $candidateStage='EVALUATOR_EXECUTION'
    $evaluationAttemptPath=Join-Path $evidenceRun 'candidate-evaluation-attempt.json'
    $evaluation=Start-Owned $PythonCommand @((Join-Path $PSScriptRoot 'evaluate.py'),'--group',$EvaluationGroup,'--port',"$httpPort",'--mysql',(Join-Path $MySqlHome 'bin/mysql.exe'),'--db-port',"$dbPort",'--ownership-directory',$runRoot,'--output',$evaluationAttemptPath) @{EXPERIMENT_A_PASSWORD=$password;EXPERIMENT_A_DB_PASSWORD=$password}
    if (-not $evaluation.WaitForExit(120000)) { throw 'Candidate evaluation timed out' }
    if ($evaluation.ExitCode -ne 0 -or -not (Test-Path -LiteralPath $evaluationAttemptPath)) { throw 'Candidate evaluator failed; no passing score inferred' }
    $score=Promote-CandidateEvaluation $evaluationAttemptPath $evaluationPath $EvaluationGroup
    $report.candidateEvaluation='EXECUTED_B_PRIVATE'; $report.candidatePassed=$score.passed; $report.candidateScoreable=$true; $report.candidateBlockingStage=$null; $report.candidateScoreable=$true
    $report.Remove('candidateBlockingStage')
  }
  $report.preparationSucceeded=$true
} catch {
  if ($CandidateDirectory -and $report.candidateEvaluation -ne 'EXECUTED_B_PRIVATE') {
    Save-BlockedCandidateEvaluation $report $EvaluationGroup $candidateStage $evaluationPath
  }
  $report.preparationSucceeded=$false; $report.failure=$_.Exception.Message
} finally {
  $stopOrder=$held.ToArray()
  [array]::Reverse($stopOrder)
  foreach ($p in $stopOrder) {
    try {
      if (-not $p.HasExited) { $p.Kill($true); if (-not $p.WaitForExit(30000)) {throw 'Owned process failed to exit'} }
      # Exact Process instances started by this invocation only; never discover/kill by port/name.
      if (-not $p.OutputTask.Wait(5000) -or -not $p.ErrorTask.Wait(5000)) {throw 'Owned process output drain timed out'}
      $output=$p.OutputTask.GetAwaiter().GetResult()+$p.ErrorTask.GetAwaiter().GetResult()
      if ($password) { $output=$output.Replace($password,'[REDACTED]') }
      Set-Content -LiteralPath (Join-Path $evidenceRun "smoke-process-$($p.Id).log") -Value $output
    } catch { $report.cleanup.processFailure=$_.Exception.Message }
  }
  $report.cleanup.portsReleased=((-not $dbPort -or -not (Test-LocalPort $dbPort)) -and (-not $httpPort -or -not (Test-LocalPort $httpPort)))
  try {
    if ($data -and (Test-Path -LiteralPath $data)) {
      $owner=Get-Content -Raw -LiteralPath (Join-Path $runRoot '.experiment-owner')
      $full=[IO.Path]::GetFullPath($data); $parent=[IO.Path]::GetFullPath($runRoot)
      if ($owner.Trim() -ne $runId -or $full -ne (Join-Path $parent 'data') -or -not $report.cleanup.portsReleased -or ((Get-Item -LiteralPath $data).Attributes -band [IO.FileAttributes]::ReparsePoint)) { throw 'Ownership/cleanup safety check failed' }
      Remove-Item -LiteralPath $full -Recurse -Force
      $report.cleanup.databaseRemoved=$true
    }
  } catch { $report.cleanup.databaseRemoved=$false; $report.cleanup.failure=$_.Exception.Message }
  try { if ($buildLog -and (Test-Path -LiteralPath $buildLog)) { Copy-Item -LiteralPath $buildLog -Destination (Join-Path $evidenceRun 'smoke-build.log') } } catch { $report.cleanup.buildArchiveFailure=$_.Exception.Message }
  try { Restore-ProcessEnvironmentSnapshot $snapshot; $report.cleanup.environmentRestored=$true } catch { $report.cleanup.environmentRestored=$false; $report.cleanup.environmentFailure=$_.Exception.Message }
  $password=$null; $fixture=$null; $hash=$null
  $report.endedAt=[datetime]::UtcNow.ToString('o')
  $report | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath (Join-Path $evidenceRun 'smoke-result.json')
  # Only this pointer is replaceable; per-run original records are immutable by convention.
  @{runId=$runId;resultPath="$runId/smoke-result.json";preparationSucceeded=$report.preparationSucceeded;experimentExecuted=$false;readiness='BLOCKED'} | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $EvidenceDirectory 'smoke-latest.json')
}
$report | ConvertTo-Json -Depth 10
if (-not $report.preparationSucceeded -or -not $report.cleanup.portsReleased -or $report.cleanup.databaseRemoved -ne $true -or -not $report.cleanup.environmentRestored) { throw 'Preparation smoke failed; see sanitized result' }
