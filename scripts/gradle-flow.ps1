# Compatibility shim. Real implementation lives in D:\buckwheat-testing\managed\scripts\gradle-flow.ps1
# and is only invoked through the unified control plane (buckwheat-jobs.mjs).
param(
    [ValidateSet('doctor','compile','test','testfull','assemble','verify','stop','custom')]
    [string]$Mode = 'compile',
    [string[]]$Tests,
    [string[]]$ExtraArgs = @(),
    [string]$GradleHome,
    [switch]$AllowConcurrent,
    [switch]$DryRun
)
$ErrorActionPreference = 'Continue'
$Node = 'C:\Program Files\nodejs\node.exe'
if (-not (Test-Path $Node)) { $Node = (Get-Command node.exe -ErrorAction Stop).Source }
$App = 'D:\buckwheat-testing\buckwheat-jobs.mjs'
$agent = if ($env:BUCKWHEAT_AGENT) { $env:BUCKWHEAT_AGENT } else { 'opencode' }
$cli = @($App, 'task', 'run', 'gradle-flow', '--arg', "Mode=$Mode", '--agent', $agent, '--wait', '--follow')
if ($Tests -and $Tests.Count) { $cli += @('--arg', ('Tests=' + ($Tests -join ','))) }
$extraFlat = @($ExtraArgs | ForEach-Object { $_ -split '\s+' } | Where-Object { $_ })
if ($extraFlat.Count) { $cli += @('--arg', ('ExtraArgs=' + ($extraFlat -join ','))) }
if ($GradleHome) { $cli += @('--arg', "GradleHome=$GradleHome") }
if ($AllowConcurrent) { $cli += @('--arg', 'AllowConcurrent=true') }
if ($DryRun) { $cli += @('--arg', 'DryRun=true') }
& $Node @cli
exit $LASTEXITCODE
