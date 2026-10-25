# Run once from an administrator PowerShell to allow only this service on the local subnet.
$ErrorActionPreference = 'Stop'
$principal = [Security.Principal.WindowsPrincipal]::new([Security.Principal.WindowsIdentity]::GetCurrent())
if (-not $principal.IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)) {
    throw 'Windows firewall changes require administrator privileges. Open an administrator PowerShell and run this file once.'
}
$runtimeFile = Join-Path $PSScriptRoot 'data/runtime.json'
if (-not (Test-Path -LiteralPath $runtimeFile)) { throw 'Run the Loop server once before enabling LAN access.' }
$pythonPath = (Get-Content -LiteralPath $runtimeFile -Raw | ConvertFrom-Json).python
if (-not $pythonPath -or -not [IO.Path]::IsPathRooted($pythonPath) -or -not (Test-Path -LiteralPath $pythonPath -PathType Leaf)) { throw 'The configured Python executable is unavailable.' }
$ruleName = 'LoopYBH-PrivateSync-8765'
if (-not (Get-NetFirewallRule -Name $ruleName -ErrorAction SilentlyContinue)) {
    New-NetFirewallRule -Name $ruleName -DisplayName 'Loop YBH personal sync (local subnet only)' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8765 -Program $pythonPath -RemoteAddress LocalSubnet -Profile Any | Out-Null
}
Write-Output 'Loop sync port 8765 is allowed only from the local subnet. HTTPS and the private connection key are still required.'
