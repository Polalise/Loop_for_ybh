param([switch]$Lan, [int]$Port = 8765)
$ErrorActionPreference = 'Stop'
$serverFile = Join-Path $PSScriptRoot 'loop_server.py'
$dataFolder = Join-Path $PSScriptRoot 'data'
$pythonPath = (Get-Command python -ErrorAction Stop).Source
$pidFile = Join-Path $dataFolder 'server.pid'
# Use the same per-data-folder mutex in stop.ps1. Hold it through PID publication
# or failed-start cleanup so a competing invocation cannot launch another backup.
$hasher = [Security.Cryptography.SHA256]::Create()
try { $lockKey = [BitConverter]::ToString($hasher.ComputeHash([Text.Encoding]::UTF8.GetBytes($dataFolder.ToUpperInvariant()))) }
finally { $hasher.Dispose() }
$mutex = [Threading.Mutex]::new($false, "Global\LoopServer-$lockKey")
$locked = $false
try {
    try { $locked = $mutex.WaitOne([TimeSpan]::FromSeconds(45)) }
    catch [Threading.AbandonedMutexException] { $locked = $true }
    if (-not $locked) { throw 'Timed out waiting for another Loop server start or stop.' }

    New-Item -ItemType Directory -Path $dataFolder -Force | Out-Null
    if (Test-Path -LiteralPath $pidFile) {
        $previousId = 0
        if ([int]::TryParse((Get-Content -LiteralPath $pidFile -Raw), [ref]$previousId) -and $previousId -gt 0) {
            $previousProcess = Get-CimInstance Win32_Process -Filter "ProcessId=$previousId"
            $scriptCommand = '^\s*(?:"[^"]+"|\S+)\s+(?:"{0}"|{0})(?:\s|$)' -f [regex]::Escape($serverFile)
            if ($previousProcess.CommandLine -and
                $previousProcess.CommandLine.Replace('/', '\') -match $scriptCommand -and
                $previousProcess.CreationDate.ToUniversalTime() -le (Get-Item -LiteralPath $pidFile).LastWriteTimeUtc) {
                Write-Output 'Loop server is already running.'
                return
            }
        }
        Remove-Item -LiteralPath $pidFile
    }

    $listenAddress = if ($Lan) { '0.0.0.0' } else { '127.0.0.1' }
    $serverProcess = $null
    $ready = $false
    try {
        $serverProcess = Start-Process -FilePath $pythonPath -ArgumentList @(('"' + $serverFile + '"'), '--host', $listenAddress, '--port', $Port) -PassThru -WindowStyle Hidden -RedirectStandardOutput (Join-Path $dataFolder 'server.log') -RedirectStandardError (Join-Path $dataFolder 'server-error.log')
        $null = $serverProcess.Handle
        # Python writes its PID after the startup backup and successful bind.
        # Only that publication confirms readiness, even if the port is already open.
        $startup = [Diagnostics.Stopwatch]::StartNew()
        while ($startup.Elapsed.TotalSeconds -lt 30) {
            if ($serverProcess.HasExited) { throw "Loop server failed. Check $dataFolder\server-error.log" }
            if ((Test-Path -LiteralPath $pidFile) -and
                ([string](Get-Content -LiteralPath $pidFile -Raw)).Trim() -eq [string]$serverProcess.Id) {
                $ready = $true
                Write-Output "Loop server started. Database: $dataFolder\central.db"
                return
            }
            Start-Sleep -Milliseconds 100
        }
        throw "Loop server did not become ready. Check $dataFolder\server-error.log"
    } finally {
        if ($serverProcess -and -not $ready) {
            try {
                if (-not $serverProcess.HasExited) { $serverProcess.Kill() }
                if (-not $serverProcess.WaitForExit(5000)) { throw 'Loop server process did not exit.' }
            } catch {
                if (-not $serverProcess.HasExited) {
                    Set-Content -LiteralPath $pidFile -Value $serverProcess.Id
                    throw
                }
            }
            if ((Test-Path -LiteralPath $pidFile) -and
                ([string](Get-Content -LiteralPath $pidFile -Raw)).Trim() -eq [string]$serverProcess.Id) {
                Remove-Item -LiteralPath $pidFile
            }
            $pendingPidFile = Join-Path $dataFolder "server-$($serverProcess.Id).pid.tmp"
            if (Test-Path -LiteralPath $pendingPidFile) { Remove-Item -LiteralPath $pendingPidFile }
        }
    }
} finally {
    if ($locked) { $mutex.ReleaseMutex() }
    $mutex.Dispose()
}
