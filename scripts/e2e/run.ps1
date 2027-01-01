# Compatibility shim. Real implementation lives in D:\buckwheat-testing\managed\scripts\e2e-suite.ps1
# and is only invoked through the unified control plane (buckwheat-jobs.mjs).
param(
    [switch]$Clean,
    [switch]$KeepData,
    [switch]$Verbose
)
$ErrorActionPreference = 'Continue'
$Node = 'C:\Program Files\nodejs\node.exe'
if (-not (Test-Path $Node)) { $Node = (Get-Command node.exe -ErrorAction Stop).Source }
$App = 'D:\buckwheat-testing\buckwheat-jobs.mjs'
$agent = if ($env:BUCKWHEAT_AGENT) { $env:BUCKWHEAT_AGENT } else { 'opencode' }
$cli = @($App, 'task', 'run', 'e2e-suite', '--agent', $agent, '--wait', '--follow')
if ($Clean) { $cli += @('--arg', 'Clean=true') }
if ($KeepData) { $cli += @('--arg', 'KeepData=true') }
if ($Verbose) { $cli += @('--arg', 'Verbose=true') }
& $Node @cli
exit $LASTEXITCODE
