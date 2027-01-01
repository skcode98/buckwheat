# Compatibility shim. Real implementation lives in D:\buckwheat-testing\managed\scripts\remote-flow.ps1
# and is only invoked through the unified control plane (buckwheat-jobs.mjs).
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
$Node = 'C:\Program Files\nodejs\node.exe'
if (-not (Test-Path $Node)) { $Node = (Get-Command node.exe -ErrorAction Stop).Source }
$App = 'D:\buckwheat-testing\buckwheat-jobs.mjs'
$agent = if ($env:BUCKWHEAT_AGENT) { $env:BUCKWHEAT_AGENT } else { 'opencode' }
$cli = @($App, 'task', 'run', 'remote-flow', '--arg', "Kind=$Kind", '--arg', "ApiLevel=$ApiLevel", '--arg', "Repo=$Repo", '--arg', "TimeoutMin=$TimeoutMin", '--agent', $agent, '--wait', '--follow')
if ($Tests) { $cli += @('--arg', "Tests=$Tests") }
if ($Ref) { $cli += @('--arg', "Ref=$Ref") }
if ($OutDir) { $cli += @('--arg', "OutDir=$OutDir") }
if ($DryRun) { $cli += @('--arg', 'DryRun=true') }
& $Node @cli
exit $LASTEXITCODE
