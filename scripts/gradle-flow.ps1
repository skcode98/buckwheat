<#
.SYNOPSIS
    Buckwheat Gradle flow - the single entry point for every local build/test run.

.DESCRIPTION
    Replaces hand-typed gradlew invocations (which drifted: three different
    GRADLE_USER_HOME values, 2>&1 | Select-Object buffering hiding progress,
    concurrent CLI+IDE builds colliding in app/build, 4 GB heaps on both
    daemons thrashing an 8 GB machine). One script now enforces the flow:

      1. PREFLIGHT  JDK >= 17, canonical GRADLE_USER_HOME, heap/worker caps in
                    gradle.properties, free-RAM warning, concurrent-build check.
      2. LOCK       build\gradle-flow.lock (PID + mode). A second flow run
                    refuses to start while the first is alive; stale locks
                    (dead PID) are reclaimed automatically.
      3. RUN        gradlew streamed live to console AND tee'd to a timestamped
                    log (build\gradle-flow\<stamp>-<mode>.log, gitignored).
                    No Select-Object buffering: progress and queueing visible.
      4. SUMMARY    duration, exit code, test totals + slowest classes parsed
                    from fresh test-result XML, APK sizes for assemble.
                    Last line is machine-greppable:
                    FLOW-RESULT: mode=... exit=... duration=... log=...

    Read the summary/log instead of re-running a build to see what happened.

.PARAMETER Mode
    doctor    Preflight only, no build. ALWAYS run this first.
    compile   :app:compileDebugKotlin            (fast sanity check)
    test      :app:testDebugUnitTest -Tests ... (targeted suite(s), required)
    testfull  :app:testDebugUnitTest             (full suite, ~20 min loaded)
    assemble  :app:assembleDebug                 (debug APK splits per ABI)
    verify    compileDebugKotlin + full unit suite in ONE invocation
    custom    gradle args from -ExtraArgs (raw gradlew escape hatch)
    stop      gradlew --stop + kill orphaned Kotlin daemons. Use when RAM is
              exhausted by coexisting old/new daemons. No lock taken.

.PARAMETER Tests
    One or more test-class patterns for -Mode test, e.g.
    -Tests "*MoneyNotificationParserTest","*PatternEngineTest"

.PARAMETER ExtraArgs
    Extra gradle arguments appended to every mode (or the whole task list
    for -Mode custom). --console=plain is added automatically if absent.

.PARAMETER GradleHome
    Override GRADLE_USER_HOME. Default: existing $env:GRADLE_USER_HOME if it
    exists, else D:\buckwheat-testing\gradle-home if D: exists, else
    <repo>\.gradle\gradle-home. NEVER switch homes between runs on a machine:
    each home = cold daemon + cold caches.

.PARAMETER AllowConcurrent
    Skip the concurrent-build refusal (emergency only; two builds in one
    daemon queue silently and collide in app/build).

.PARAMETER DryRun
    Preflight + print the exact gradle command, execute nothing.

.EXAMPLE
    .\scripts\gradle-flow.ps1 -Mode doctor
    .\scripts\gradle-flow.ps1 -Mode compile
    .\scripts\gradle-flow.ps1 -Mode test -Tests "*MoneyNotificationParserTest"
    .\scripts\gradle-flow.ps1 -Mode testfull
    .\scripts\gradle-flow.ps1 -Mode stop

.NOTES
    Exit codes: 0 = pass / preflight ok, 1 = gradle failed,
    2 = preflight fatal (no JDK 17 / no gradlew), 3 = concurrent build running,
    4 = another gradle-flow run holds the lock.
    PS 5.1 safe: no &&, no ?? operators. Full agent flow: MASTER.md section 16.
#>
param(
    [ValidateSet('doctor','compile','test','testfull','assemble','verify','stop','custom')]
    [string]$Mode = 'compile',
    [string[]]$Tests,
    [string[]]$ExtraArgs = @(),
    [string]$GradleHome,
    [switch]$AllowConcurrent,
    [switch]$DryRun
)

# job-run.ps1 passes -GradleArgs as ONE space-joined token (powershell -File
# binds only the first value of a [string[]] param), so split it back here.
# Each extra arg must therefore stay a single token without spaces.
$ExtraArgs = @($ExtraArgs | ForEach-Object { $_ -split '\s+' } | Where-Object { $_ })

$script:RepoRoot  = Split-Path -Parent $PSScriptRoot
$script:Gradlew   = Join-Path $script:RepoRoot 'gradlew.bat'
$script:FlowDir   = Join-Path $script:RepoRoot 'build\gradle-flow'
$script:LockPath  = Join-Path $script:FlowDir 'gradle-flow.lock'
$script:LockOwned = $false
$script:PreflightFailed = $false

function Write-Flow($msg) { Write-Host "[$Mode] $msg" }
function Warn-Flow($msg)  { Write-Host "WARN: $msg" -ForegroundColor Yellow }

function Get-ConcurrentBuilds {
    # A running GradleWrapperMain client = someone (other tab/agent/IDE sync)
    # is building RIGHT NOW. Daemon java processes are fine and ignored.
    $found = @()
    try {
        $procs = Get-CimInstance Win32_Process -Filter "Name='java.exe'" -ErrorAction Stop
        foreach ($p in $procs) {
            if ($p.CommandLine -match 'GradleWrapperMain') { $found += $p }
        }
    } catch { Warn-Flow "concurrent-build check unavailable: $($_.Exception.Message)" }
    return $found
}

function Get-HeapInfo {
    # Drift guard: warn (never fail) if caps were raised back to the thrash setup.
    $propsPath = Join-Path $script:RepoRoot 'gradle.properties'
    $info = @{}
    if (Test-Path $propsPath) {
        foreach ($line in (Get-Content $propsPath)) {
            if ($line -match '^\s*([^#\s=]+)\s*=\s*(.*)$') { $info[$Matches[1].Trim()] = $Matches[2].Trim() }
        }
    }
    $expect = @(
        @{ Key='org.gradle.jvmargs';          Want='2048';                Why='Gradle daemon heap cap (8 GB machine)' },
        @{ Key='kotlin.daemon.jvmargs';       Want='2048';                Why='Kotlin daemon heap cap; NEVER 4 GB on both daemons' },
        @{ Key='org.gradle.workers.max';      Want='4';                   Why='worker cap; default = CPU count thrashes RAM' },
        @{ Key='android.nonTransitiveRClass'; Want='true';                Why='smaller app R, less whole-app recompile' },
        @{ Key='android.nonFinalResIds';      Want='true';                Why='AGP 8 default; final R fields inline' }
    )
    foreach ($e in $expect) {
        $val = $info[$e.Key]
        if ($null -eq $val) {
            Warn-Flow "$($e.Key) missing (expected ~$($e.Want)m) - $($e.Why). See MASTER.md s16."
        } elseif ($val -notmatch [regex]::Escape($e.Want)) {
            Warn-Flow "$($e.Key)=$val differs from expected $($e.Want) - $($e.Why). See MASTER.md s16."
        } else {
            Write-Flow "ok $($e.Key) present (expected $($e.Want))"
        }
    }
}

function Acquire-Lock {
    New-Item -ItemType Directory -Path $script:FlowDir -Force | Out-Null
    if (Test-Path $script:LockPath) {
        $ownerPid = $null
        try { $ownerPid = [int]((Get-Content $script:LockPath -Raw).Trim()) } catch {}
        $alive = $false
        if ($ownerPid) { $alive = [bool](Get-Process -Id $ownerPid -ErrorAction SilentlyContinue) }
        if ($alive) {
            Write-Host "LOCKED: another gradle-flow run (PID $ownerPid) is active. Wait for it or inspect $script:LockPath" -ForegroundColor Red
            return $false
        }
        Warn-Flow "stale lock (PID $ownerPid dead) reclaimed"
        Remove-Item $script:LockPath -Force -ErrorAction SilentlyContinue
    }
    Set-Content -Path $script:LockPath -Value $PID -Encoding Ascii
    $script:LockOwned = $true
    return $true
}

function Release-Lock {
    if ($script:LockOwned -and (Test-Path $script:LockPath)) {
        try {
            if ([int]((Get-Content $script:LockPath -Raw).Trim()) -eq $PID) {
                Remove-Item $script:LockPath -Force -ErrorAction SilentlyContinue
            }
        } catch {}
    }
    $script:LockOwned = $false
}

function Invoke-Preflight {
    Write-Host "===== GRADLE FLOW PREFLIGHT (mode=$Mode) =====" -ForegroundColor Cyan
    Write-Flow "repo: $script:RepoRoot"
    if (-not (Test-Path $script:Gradlew)) {
        Write-Host "FATAL: gradlew.bat not found at $script:Gradlew" -ForegroundColor Red
        $script:PreflightFailed = $true; return
    }

    # JDK: java -version writes to stderr; PS 5.1 turns that into a terminating
    # error under EAP=Stop, so drop to Continue just for this probe.
    $saved = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    $jv = (& java -version 2>&1 | Out-String)
    $ErrorActionPreference = $saved
    if ($jv -match 'version "(\d+)') {
        $jdk = [int]$Matches[1]
        Write-Flow "JDK major: $jdk"
        if ($jdk -lt 17) {
            Write-Host "FATAL: JDK $jdk < 17 (project needs 17+). Fix JAVA_HOME/PATH, do not downgrade the project." -ForegroundColor Red
            $script:PreflightFailed = $true
        }
    } else {
        Warn-Flow "could not parse java version"
    }

    # Canonical gradle home (see MASTER.md s2/s16 - one home, always).
    $home_ = $null
    if ($GradleHome) { $home_ = $GradleHome }
    elseif ($env:GRADLE_USER_HOME -and (Test-Path $env:GRADLE_USER_HOME)) { $home_ = $env:GRADLE_USER_HOME }
    elseif (Test-Path 'D:\buckwheat-testing\gradle-home') { $home_ = 'D:\buckwheat-testing\gradle-home' }
    else { $home_ = Join-Path $script:RepoRoot '.gradle\gradle-home' }
    $env:GRADLE_USER_HOME = $home_
    Write-Flow "GRADLE_USER_HOME: $home_"
    if ((Test-Path 'D:\android-avd') -and -not $env:ANDROID_AVD_HOME) { $env:ANDROID_AVD_HOME = 'D:\android-avd' }

    Get-HeapInfo

    try {
        $os = Get-CimInstance Win32_OperatingSystem -ErrorAction Stop
        $freeGb = [math]::Round($os.FreePhysicalMemory / 1MB, 2)
        Write-Flow "free RAM: $freeGb GB"
        if ($freeGb -lt 1.0) { Warn-Flow "free RAM <$freeGb GB: expect paging/thrash. Consider -Mode stop to free daemons, close other builds." }
    } catch { Warn-Flow "RAM check unavailable: $($_.Exception.Message)" }

    $running = Get-ConcurrentBuilds
    if ($running.Count -gt 0) {
        foreach ($p in $running) {
            $cmd = $p.CommandLine
            if ($cmd.Length -gt 160) { $cmd = $cmd.Substring(0,160) + '...' }
            Write-Host "CONCURRENT BUILD: java PID $($p.ProcessId): $cmd" -ForegroundColor Red
        }
        if (-not $AllowConcurrent) {
            Write-Host "REFUSING: another build is running (one daemon serializes builds; two clients collide in app/build -> KSP path errors). Wait for it, or pass -AllowConcurrent if you really mean it." -ForegroundColor Red
            $script:PreflightFailed = $true; $script:ConcurrentRefused = $true
        } else { Warn-Flow "continuing despite concurrent build (-AllowConcurrent)" }
    } else {
        Write-Flow "no concurrent GradleWrapperMain build"
    }
    Write-Host "===== PREFLIGHT DONE =====" -ForegroundColor Cyan
}

function Get-GradleArgs {
    $hasConsole = $ExtraArgs | Where-Object { $_ -match 'console' }
    $common = @()
    if (-not $hasConsole) { $common += '--console=plain' }
    switch ($Mode) {
        'compile'  { return @(':app:compileDebugKotlin') + $common + $ExtraArgs }
        'assemble' { return @(':app:assembleDebug') + $common + $ExtraArgs }
        'testfull' { return @(':app:testDebugUnitTest') + $common + $ExtraArgs }
        'verify'   { return @(':app:compileDebugKotlin', ':app:testDebugUnitTest') + $common + $ExtraArgs }
        'test' {
            if (-not $Tests -or $Tests.Count -eq 0) { throw "-Mode test requires -Tests <pattern> (or use -Mode testfull)" }
            $a = @(':app:testDebugUnitTest')
            foreach ($t in $Tests) { $a += @('--tests', $t) }
            return $a + $common + $ExtraArgs
        }
        'custom' {
            if (-not $ExtraArgs -or $ExtraArgs.Count -eq 0) { throw "-Mode custom requires -ExtraArgs <gradle args...>" }
            return $common + $ExtraArgs
        }
        default { throw "mode $Mode has no gradle task mapping" }
    }
}

function Show-TestSummary([string]$resultsDir, [datetime]$since) {
    if (-not (Test-Path $resultsDir)) { Write-Flow "no test-results dir at $resultsDir"; return }
    # Only files this run wrote: a filtered run must not report stale full-run XML.
    $files = Get-ChildItem $resultsDir -Filter '*.xml' | Where-Object { $_.LastWriteTime -ge $since.AddSeconds(-10) }
    if (-not $files) { Write-Flow "no fresh test XML (task may not have run)"; return }
    $totT=0; $totF=0; $totE=0; $totS=0; $rows=@(); $bad=@()
    foreach ($f in $files) {
        try {
            [xml]$x = Get-Content $f.FullName -Raw
            $s = $x.testsuite
            $t=[int]$s.tests; $fa=[int]$s.failures; $er=[int]$s.errors; $sk=[int]$s.skipped
            $totT+=$t; $totF+=$fa; $totE+=$er; $totS+=$sk
            $rows += [PSCustomObject]@{ Class=$s.name; Tests=$t; Sec=[math]::Round([double]$s.time,2) }
            if (($fa+$er) -gt 0) { $bad += "$($s.name) failures=$fa errors=$er (see app/build/reports/tests/testDebugUnitTest/index.html)" }
        } catch { Warn-Flow "unparseable test XML: $($f.Name)" }
    }
    Write-Host "----- TEST SUMMARY (this run) -----" -ForegroundColor Cyan
    Write-Host "tests=$totT failures=$totF errors=$totE skipped=$totS classes=$($rows.Count)"
    foreach ($b in $bad) { Write-Host "FAILED: $b" -ForegroundColor Red }
    Write-Host "slowest classes:"
    $rows | Sort-Object Sec -Descending | Select-Object -First 5 | ForEach-Object { Write-Host ("  {0,-60} {1,3} tests {2}s" -f $_.Class, $_.Tests, $_.Sec) }
}

function Show-ApkSummary([datetime]$since) {
    $apkDir = Join-Path $script:RepoRoot 'app\build\outputs\apk\debug'
    if (-not (Test-Path $apkDir)) { return }
    $apks = Get-ChildItem $apkDir -Filter '*.apk' | Where-Object { $_.LastWriteTime -ge $since.AddSeconds(-10) }
    if ($apks) {
        Write-Host "----- APK SUMMARY (this run) -----" -ForegroundColor Cyan
        foreach ($a in $apks) { Write-Host ("  {0}  {1} MB" -f $a.Name, [math]::Round($a.Length/1MB,1)) }
    }
}

# ---------------- stop mode: no lock, no concurrent refusal ----------------
if ($Mode -eq 'stop') {
    if ($env:GRADLE_USER_HOME -and (Test-Path $env:GRADLE_USER_HOME)) { $script:GradleHomeResolved = $env:GRADLE_USER_HOME }
    elseif (Test-Path 'D:\buckwheat-testing\gradle-home') { $script:GradleHomeResolved = 'D:\buckwheat-testing\gradle-home' }
    else { $script:GradleHomeResolved = Join-Path $script:RepoRoot '.gradle\gradle-home' }
    $env:GRADLE_USER_HOME = $script:GradleHomeResolved
    Write-Host "===== GRADLE FLOW STOP (home=$($script:GradleHomeResolved)) =====" -ForegroundColor Cyan
    $saved = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    & $script:Gradlew --stop --console=plain
    $stopCode = $LASTEXITCODE
    $ErrorActionPreference = $saved
    # gradlew --stop does NOT reap orphaned Kotlin daemons (7200s autoshutdown);
    # on an 8 GB machine each orphan holds ~2 GB. Kill only Kotlin compile daemons.
    try {
        $orphans = Get-CimInstance Win32_Process -Filter "Name='java.exe'" |
            Where-Object { $_.CommandLine -match 'KotlinCompileDaemon' }
        foreach ($p in $orphans) {
            Write-Flow "killing orphan Kotlin daemon PID $($p.ProcessId)"
            Stop-Process -Id $p.ProcessId -Force -ErrorAction SilentlyContinue
        }
        if (-not $orphans) { Write-Flow "no orphan Kotlin daemons" }
    } catch { Warn-Flow "orphan sweep failed: $($_.Exception.Message)" }
    Write-Host "FLOW-RESULT: mode=stop exit=$stopCode duration=0s log=none"
    exit 0
}

# ---------------- doctor: preflight only ----------------
Invoke-Preflight
if ($script:PreflightFailed) {
    if ($script:ConcurrentRefused) { exit 3 } else { exit 2 }
}
if ($Mode -eq 'doctor') {
    Write-Host "FLOW-RESULT: mode=doctor exit=0 duration=0s log=none"
    Write-Flow "next: -Mode compile (sanity) | -Mode test -Tests '*ClassName*' | -Mode testfull | -Mode assemble"
    exit 0
}

# ---------------- assemble args + lock ----------------
try { $gargs = Get-GradleArgs } catch { Write-Host "FATAL: $($_.Exception.Message)" -ForegroundColor Red; exit 2 }
Write-Flow "gradle args: $($gargs -join ' ')"
if ($DryRun) {
    Write-Host "DRY-RUN: not executing, no lock taken."
    Write-Host "FLOW-RESULT: mode=$Mode exit=0 duration=0s log=none dryRun=true"
    exit 0
}
if (-not (Acquire-Lock)) { exit 4 }

New-Item -ItemType Directory -Path $script:FlowDir -Force | Out-Null
$stamp = Get-Date -Format 'yyyyMMdd-HHmmss'
$logPath = Join-Path $script:FlowDir "$stamp-$Mode.log"
$startTime = Get-Date
$exitCode = 1
try {
    $sw = [System.Diagnostics.Stopwatch]::StartNew()
    $saved = $ErrorActionPreference; $ErrorActionPreference = 'Continue'
    & $script:Gradlew @gargs 2>&1 | Tee-Object -FilePath $logPath
    $exitCode = $LASTEXITCODE
    if ($null -eq $exitCode) { $exitCode = 1 }
    $ErrorActionPreference = $saved
    $sw.Stop()
    $dur = '{0}m{1:D2}s' -f [int]$sw.Elapsed.TotalMinutes, $sw.Elapsed.Seconds
} finally {
    Release-Lock
}

Write-Host "===== GRADLE FLOW SUMMARY =====" -ForegroundColor Cyan
Write-Host "mode=$Mode exit=$exitCode duration=$dur log=$logPath"
if ($exitCode -eq 0) { Write-Host "result=PASS" -ForegroundColor Green } else { Write-Host "result=FAIL (full log above; tail: Get-Content `"$logPath`" -Tail 40)" -ForegroundColor Red }
if ($Mode -in @('test','testfull','verify')) {
    Show-TestSummary (Join-Path $script:RepoRoot 'app\build\test-results\testDebugUnitTest') $startTime
}
if ($Mode -eq 'assemble') { Show-ApkSummary $startTime }
Write-Host "FLOW-RESULT: mode=$Mode exit=$exitCode duration=$dur log=$logPath"
exit $exitCode
