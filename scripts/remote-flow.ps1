<#
.SYNOPSIS
  One-command remote build/test/emulator run on GitHub Actions (temp-run.yml).
  Dispatches, waits, downloads artifacts, extracts errors/totals. No manual gh steps.

.DESCRIPTION
  Local PC runs no Gradle at all. All heavy work happens on an ubuntu runner.
  Usage:
    .\scripts\remote-flow.ps1 -Kind testfull
    .\scripts\remote-flow.ps1 -Kind test -Tests '*PatternEngineTest*'
    .\scripts\remote-flow.ps1 -Kind emulator-smoke
    .\scripts\remote-flow.ps1 -Kind connected -ApiLevel 35
  Exit codes: 0 remote success, 1 remote failure, 2 dispatch/timeout error.
  Final line is greppable: REMOTE-FLOW: kind=.. run=.. conclusion=.. dir=..

.PARAMETER Kind
  compile | test | testfull | assemble | connected | emulator-smoke (default testfull)
.PARAMETER Tests
  Optional --tests pattern, only used with -Kind test.
.PARAMETER ApiLevel
  Emulator API level (connected / emulator-smoke), default 35.
.PARAMETER Repo
  GitHub repo slug. Default skcode98/buckwheat (bare gh resolves the upstream
  remote danilkinkin/buckwheat and 404s on this fork workflow).
.PARAMETER Ref
  Optional branch/ref to dispatch on. Default: repo default branch.
.PARAMETER OutDir
  Artifact download dir. Default build\remote-flow\<runId>.
.PARAMETER TimeoutMin
  Max minutes to wait for completion (default 70). Run continues remotely on timeout.
.PARAMETER DryRun
  Print the exact gh commands that would run; call nothing.
#>
[CmdletBinding()]
param(
    [ValidateSet('compile','test','testfull','assemble','connected','emulator-smoke')]
    [string]$Kind = 'testfull',
    [string]$Tests = '',
    [ValidateSet('29','34','35','36')]
    [string]$ApiLevel = '35',
    [string]$Repo = 'skcode98/buckwheat',
    [string]$Ref = '',
    [string]$OutDir = '',
    [int]$TimeoutMin = 70,
    [switch]$DryRun
)
$ErrorActionPreference = 'Continue'
$RepoRoot = Split-Path -Parent $PSScriptRoot

if ($Tests -ne '' -and $Kind -ne 'test') {
    Write-Warning "remote-flow: -Tests ignored for kind=$Kind (only kind=test filters)"
}

$dispatchArgs = @('workflow','run','temp-run.yml','-R',$Repo,'-f',"kind=$Kind",'-f',"api_level=$ApiLevel")
if ($Tests -ne '' -and $Kind -eq 'test') { $dispatchArgs += @('-f',"tests=$Tests") }
if ($Ref -ne '') { $dispatchArgs += @('--ref',$Ref) }

if ($DryRun) {
    Write-Host "[remote] DryRun - would dispatch:"
    Write-Host ("gh " + ($dispatchArgs -join ' '))
    Write-Host "[remote] then poll: gh run view <id> -R $Repo --json status,conclusion"
    Write-Host "[remote] then:     gh run download <id> -R $Repo --dir <OutDir>"
    exit 0
}

# --- dispatch (capture run id from printed URL; fallback: newest run in list) ---
Write-Host "[remote] dispatching kind=$Kind repo=$Repo"
$dispatchOut = (& gh @dispatchArgs 2>&1 | Out-String)
$dispatchExit = $LASTEXITCODE
Write-Host $dispatchOut.Trim()
if ($dispatchExit -ne 0) {
    Write-Host "[remote] FATAL: gh workflow run failed exit=$dispatchExit"
    exit 2
}
$runId = $null
$m = [regex]::Match($dispatchOut, '/runs/(\d+)')
if ($m.Success) { $runId = $m.Groups[1].Value }
if (-not $runId) {
    $listJson = (& gh run list -R $Repo --workflow temp-run.yml --limit 1 --json databaseId 2>$null | Out-String)
    $first = ($listJson | ConvertFrom-Json)[0]
    if ($first) { $runId = [string]$first.databaseId }
}
if (-not $runId) {
    Write-Host "[remote] FATAL: could not determine run id (dispatch output had no /runs/<id>)"
    exit 2
}
Write-Host "[remote] run=$runId url=https://github.com/$Repo/actions/runs/$runId"

if ($OutDir -eq '') { $OutDir = Join-Path $RepoRoot "build\remote-flow\$runId" }

# --- wait (quiet poll; safe to run in a background shell) ---
$deadline = (Get-Date).AddMinutes($TimeoutMin)
$start = Get-Date
$conclusion = $null
while ((Get-Date) -lt $deadline) {
    $viewJson = (& gh run view $runId -R $Repo --json status,conclusion 2>$null | Out-String)
    if ($viewJson.Trim() -ne '') {
        $v = $viewJson | ConvertFrom-Json
        if ($v.status -eq 'completed') { $conclusion = $v.conclusion; break }
    }
    $elapsed = [int]((Get-Date) - $start).TotalSeconds
    Write-Host "[remote] waiting run=$runId elapsed=${elapsed}s"
    Start-Sleep 20
}
if (-not $conclusion) {
    Write-Host "[remote] TIMEOUT after ${TimeoutMin}m; run continues remotely: https://github.com/$Repo/actions/runs/$runId"
    Write-Host "REMOTE-FLOW: kind=$Kind run=$runId conclusion=timeout dir="
    exit 2
}
Write-Host "[remote] finished conclusion=$conclusion"

# --- download artifacts ---
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null
& gh run download $runId -R $Repo --dir $OutDir 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { Write-Warning "remote-flow: artifact download failed exit=$LASTEXITCODE (see run page)" }

# --- extract errors from gradle log ---
$logFile = Get-ChildItem -Path $OutDir -Recurse -Filter 'gradle-temp.log' -ErrorAction SilentlyContinue | Select-Object -First 1
if ($logFile) {
    Write-Host "[remote] log errors:"
    $hits = Select-String -Path $logFile.FullName -Pattern 'FAILED|error:|What went wrong|BUILD FAILED' | Select-Object -First 15
    if ($hits) { $hits | ForEach-Object { Write-Host ("  " + $_.Line.Trim()) } } else { Write-Host "  (none found)" }
}

# --- extract test totals + failures from XML ---
# Use XmlDocument SelectNodes: PowerShell adapted XML (@($x.testsuite)) enumerates
# child nodes for a single-suite file and silently reads totals as 0.
$xmlFiles = Get-ChildItem -Path $OutDir -Recurse -Filter '*.xml' -ErrorAction SilentlyContinue |
    Where-Object { $_.FullName -match 'test-results' }
if ($xmlFiles) {
    $tot = @{tests=0; failures=0; errors=0; skipped=0}
    $failed = @()
    foreach ($f in $xmlFiles) {
        try { $doc = New-Object Xml.XmlDocument; $doc.Load($f.FullName) } catch { continue }
        foreach ($s in $doc.SelectNodes('//testsuite')) {
            foreach ($k in @('tests','failures','errors','skipped')) {
                $v = $s.GetAttribute($k)
                if ($v) { $tot[$k] += [int]([double]$v) }
            }
            foreach ($tc in $s.SelectNodes('testcase')) {
                $bad = $tc.SelectSingleNode('failure')
                if (-not $bad) { $bad = $tc.SelectSingleNode('error') }
                if ($bad) {
                    $failed += "$($tc.GetAttribute('classname'))#$($tc.GetAttribute('name')): $($bad.GetAttribute('message'))"
                }
            }
        }
    }
    Write-Host "[remote] tests=$($tot.tests) failures=$($tot.failures) errors=$($tot.errors) skipped=$($tot.skipped)"
    $failed | Select-Object -First 20 | ForEach-Object { Write-Host "  FAILED $_" }
}

Write-Host "REMOTE-FLOW: kind=$Kind run=$runId conclusion=$conclusion dir=$OutDir"
if ($conclusion -eq 'success') { exit 0 } else { exit 1 }
