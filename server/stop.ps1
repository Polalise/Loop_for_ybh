$ErrorActionPreference = 'Stop'
$pidFile = Join-Path $PSScriptRoot 'data/server.pid'
if (-not (Test-Path -LiteralPath $pidFile)) { return }
$serverProcessId = [int](Get-Content -LiteralPath $pidFile)
$serverFile = Join-Path $PSScriptRoot 'loop_server.py'
$serverProcess = Get-CimInstance Win32_Process -Filter "ProcessId=$serverProcessId" -ErrorAction SilentlyContinue
if ($serverProcess -and $serverProcess.CommandLine.Replace('/', '\').Contains($serverFile)) { Stop-Process -Id $serverProcessId }
Remove-Item -LiteralPath $pidFile
