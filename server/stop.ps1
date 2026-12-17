$ErrorActionPreference = 'Stop'
$dataFolder = Join-Path $PSScriptRoot 'data'
$pidFile = Join-Path $dataFolder 'server.pid'
$serverFile = Join-Path $PSScriptRoot 'loop_server.py'
# Wait for start.ps1 to publish the PID or clean up its child.
$hasher = [Security.Cryptography.SHA256]::Create()
try { $lockKey = [BitConverter]::ToString($hasher.ComputeHash([Text.Encoding]::UTF8.GetBytes($dataFolder.ToUpperInvariant()))) }
finally { $hasher.Dispose() }
$mutex = [Threading.Mutex]::new($false, "Global\LoopServer-$lockKey")
$locked = $false
try {
    try { $locked = $mutex.WaitOne([TimeSpan]::FromSeconds(45)) }
    catch [Threading.AbandonedMutexException] { $locked = $true }
    if (-not $locked) { throw 'Timed out waiting for another Loop server start or stop.' }
    if (-not (Test-Path -LiteralPath $pidFile)) { return }

    $serverProcessId = 0
    if ([int]::TryParse((Get-Content -LiteralPath $pidFile -Raw), [ref]$serverProcessId) -and $serverProcessId -gt 0) {
        $owner = Get-CimInstance Win32_Process -Filter "ProcessId=$serverProcessId"
        $scriptCommand = '^\s*(?:"[^"]+"|\S+)\s+(?:"{0}"|{0})(?:\s|$)' -f [regex]::Escape($serverFile)
        if ($owner.CommandLine -and $owner.CommandLine.Replace('/', '\') -match $scriptCommand) {
            $serverProcess = Get-Process -Id $serverProcessId -ErrorAction SilentlyContinue
            if ($serverProcess -and $serverProcess.Handle -and -not $serverProcess.HasExited -and
                $serverProcess.StartTime.ToUniversalTime() -le (Get-Item -LiteralPath $pidFile).LastWriteTimeUtc) {
                try { $serverProcess.Kill() }
                catch { if (-not $serverProcess.HasExited) { throw } }
                if (-not $serverProcess.WaitForExit(5000)) { throw 'Loop server process did not exit.' }
            }
        }
    }
    Remove-Item -LiteralPath $pidFile
} finally {
    if ($locked) { $mutex.ReleaseMutex() }
    $mutex.Dispose()
}
