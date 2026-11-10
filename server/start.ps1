param([switch]$Lan, [int]$Port = 8765)
$ErrorActionPreference = 'Stop'
$serverFile = Join-Path $PSScriptRoot 'loop_server.py'
$dataFolder = Join-Path $PSScriptRoot 'data'
$pythonPath = (Get-Command python -ErrorAction Stop).Source
New-Item -ItemType Directory -Path $dataFolder -Force | Out-Null
$pidFile = Join-Path $dataFolder 'server.pid'
if (Test-Path -LiteralPath $pidFile) {
    $previousId = [int](Get-Content -LiteralPath $pidFile)
    $previousProcess = Get-CimInstance Win32_Process -Filter "ProcessId=$previousId" -ErrorAction SilentlyContinue
    if ($previousProcess -and $previousProcess.CommandLine.Replace('/', '\').Contains($serverFile)) {
        Write-Output 'Loop server is already running.'
        return
    }
}
$listenAddress = if ($Lan) { '0.0.0.0' } else { '127.0.0.1' }
$serverProcess = Start-Process -FilePath $pythonPath -ArgumentList @(('"' + $serverFile + '"'), '--host', $listenAddress, '--port', $Port) -PassThru -WindowStyle Hidden -RedirectStandardOutput (Join-Path $dataFolder 'server.log') -RedirectStandardError (Join-Path $dataFolder 'server-error.log')
# The startup backup (meal photos included) runs before listening, so allow up to about 30 seconds.
$readyAttempts = 300
for ($attempt = 0; $attempt -lt $readyAttempts; $attempt++) {
    if ($serverProcess.HasExited) { throw "Loop server failed. Check $dataFolder\server-error.log" }
    $probe = [Net.Sockets.TcpClient]::new()
    try { $probe.Connect('127.0.0.1', $Port); break } catch { Start-Sleep -Milliseconds 100 } finally { $probe.Dispose() }
}
if ($attempt -eq $readyAttempts) { throw "Loop server did not become ready. Check $dataFolder\server-error.log" }
Set-Content -LiteralPath $pidFile -Value $serverProcess.Id
Write-Output "Loop server started. Database: $dataFolder\central.db"
