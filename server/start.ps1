param([switch]$Lan, [int]$Port = 8765, [switch]$Stop)
$ErrorActionPreference = 'Stop'
$serverFile = Join-Path $PSScriptRoot 'loop_server.py'
$dataFolder = Join-Path $PSScriptRoot 'data'
$pidFile = Join-Path $dataFolder 'server.pid'
if ($Stop) {
    if (-not (Test-Path -LiteralPath $dataFolder -PathType Container)) { return }
} else {
    [IO.Directory]::CreateDirectory($dataFolder) | Out-Null
}

# Opening the directory follows junctions. Its volume serial and file index
# identify the same directory even when start.ps1 and stop.ps1 use different paths.
if (-not ('LoopServerDirectory' -as [type])) {
    Add-Type -TypeDefinition @'
using System;
using System.ComponentModel;
using System.Runtime.InteropServices;
using Microsoft.Win32.SafeHandles;
using FILETIME = System.Runtime.InteropServices.ComTypes.FILETIME;

public static class LoopServerDirectory
{
    [StructLayout(LayoutKind.Sequential)]
    private struct FileInformation
    {
        public uint Attributes;
        public FILETIME CreationTime, LastAccessTime, LastWriteTime;
        public uint VolumeSerial, SizeHigh, SizeLow, LinkCount, IndexHigh, IndexLow;
    }

    [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern SafeFileHandle CreateFile(string path, uint access, uint share,
        IntPtr security, uint disposition, uint flags, IntPtr template);

    [DllImport("kernel32.dll", SetLastError = true)]
    private static extern bool GetFileInformationByHandle(SafeFileHandle handle, out FileInformation info);

    public static string GetId(string path)
    {
        const uint shareReadWriteDelete = 7;
        const uint openExisting = 3;
        const uint backupSemantics = 0x02000000;
        using (var handle = CreateFile(path, 0, shareReadWriteDelete, IntPtr.Zero,
            openExisting, backupSemantics, IntPtr.Zero))
        {
            FileInformation info;
            if (handle.IsInvalid || !GetFileInformationByHandle(handle, out info))
                throw new Win32Exception(Marshal.GetLastWin32Error());
            return String.Format("{0:X8}-{1:X8}{2:X8}", info.VolumeSerial, info.IndexHigh, info.IndexLow);
        }
    }
}
'@
}

function Get-LoopServerDataArgument([string]$CommandLine) {
    # An odd run of backslashes escapes a quote. An even run before a
    # delimiter encodes half as many literal backslashes (e.g. a quoted path).
    $command = $CommandLine.Trim([char[]]@(' ', "`t"))
    if ($command -match '(?<!\\)(?:\\\\)*\\"') { return }
    $tokens = [regex]::Matches($command, '\G[ \t]*(?<arg>[^\s"]*"[^"\r\n]*"|[^\s"]+)(?=[ \t]|$)')
    if ($tokens.Count -lt 2) { return }
    $lastToken = $tokens[$tokens.Count - 1]
    if ($lastToken.Index + $lastToken.Length -ne $command.Length) { return }
    $arguments = @($tokens | ForEach-Object {
        $value = [regex]::Replace($_.Groups['arg'].Value, '\\+(?=")', {
            param($backslashes)
            $backslashes.Value.Substring(0, $backslashes.Length / 2)
        })
        $value.Replace('"', '')
    })

    $absolutePath = '^(?:[A-Za-z]:[\\/]|[\\/]{2})'
    $ownerScript = $arguments[1]
    if ($ownerScript -notmatch $absolutePath -or $ownerScript -notmatch '[\\/]loop_server\.py$') { return }
    $ownerData = $null
    for ($index = 2; $index -lt $arguments.Count; $index++) {
        $option = [regex]::Match($arguments[$index], '^(?<name>--(?:data|host|port|backup-copy))(?:=(?<value>.*))?$')
        if (-not $option.Success) { return }
        if ($option.Groups['value'].Success) {
            $value = $option.Groups['value'].Value
        } else {
            $index++
            if ($index -ge $arguments.Count -or $arguments[$index].StartsWith('-')) { return }
            $value = $arguments[$index]
        }
        # argparse uses the last occurrence of a store option.
        if ($option.Groups['name'].Value -eq '--data') { $ownerData = $value }
    }
    if ($null -eq $ownerData) {
        # Existing servers started before --data was passed use the script's data folder.
        $scriptItem = Get-Item -LiteralPath $ownerScript -ErrorAction SilentlyContinue
        if (-not $scriptItem -or $scriptItem.LinkType) { return }
        $ownerData = Join-Path $scriptItem.DirectoryName 'data'
    }
    if ($ownerData -match $absolutePath) {
        $path = $ownerData.Replace('/', '\')
        if ($path.Length -gt [IO.Path]::GetPathRoot($path).Length) { $path = $path.TrimEnd('\') }
        return $path
    }
}

function Get-LoopServerOwner {
    $trackedId = 0
    if (-not [int]::TryParse((Get-Content -LiteralPath $pidFile -Raw), [ref]$trackedId) -or $trackedId -le 0) { return }
    $owner = Get-CimInstance Win32_Process -Filter "ProcessId=$trackedId"
    if (-not $owner) { return }
    $ownershipError = "Cannot verify ownership of Loop server PID $trackedId. PID file was kept."
    if (-not $owner.CreationDate) { throw $ownershipError }
    if ($owner.CreationDate.ToUniversalTime() -gt (Get-Item -LiteralPath $pidFile).LastWriteTimeUtc) { return }
    if (-not $owner.CommandLine -or $owner.Name -notmatch '^python(?:[0-9]+(?:\.[0-9]+)*)?w?\.exe$') { throw $ownershipError }

    $ownerData = Get-LoopServerDataArgument $owner.CommandLine
    if (-not $ownerData -or -not (Test-Path -LiteralPath $ownerData -PathType Container)) { throw $ownershipError }
    if ([LoopServerDirectory]::GetId($ownerData) -eq $lockKey) { return $owner }
}

$lockKey = [LoopServerDirectory]::GetId($dataFolder)
$mutex = [Threading.Mutex]::new($false, "Global\LoopServer-$lockKey")
$locked = $false
try {
    try { $locked = $mutex.WaitOne([TimeSpan]::FromSeconds(45)) }
    catch [Threading.AbandonedMutexException] { $locked = $true }
    if (-not $locked) { throw 'Timed out waiting for another Loop server start or stop.' }

    if (Test-Path -LiteralPath $pidFile) {
        $owner = Get-LoopServerOwner
        if ($owner) {
            if (-not $Stop) {
                Write-Output 'Loop server is already running.'
                return
            }
            $trackedProcess = Get-Process -Id $owner.ProcessId -ErrorAction SilentlyContinue
            if ($trackedProcess -and $trackedProcess.Handle -and -not $trackedProcess.HasExited -and
                $trackedProcess.StartTime.ToUniversalTime() -le (Get-Item -LiteralPath $pidFile).LastWriteTimeUtc) {
                try { $trackedProcess.Kill() }
                catch { if (-not $trackedProcess.HasExited) { throw } }
                if (-not $trackedProcess.WaitForExit(5000)) { throw 'Loop server process did not exit.' }
            }
        }
        Remove-Item -LiteralPath $pidFile
    }
    if ($Stop) { return }

    $pythonPath = (Get-Command python -ErrorAction Stop).Source
    $listenAddress = if ($Lan) { '0.0.0.0' } else { '127.0.0.1' }
    $serverProcess = $null
    $ready = $false
    try {
        $serverProcess = Start-Process -FilePath $pythonPath -ArgumentList @(('"' + $serverFile + '"'), '--data', ('"' + $dataFolder + '"'), '--host', $listenAddress, '--port', $Port) -PassThru -WindowStyle Hidden -RedirectStandardOutput (Join-Path $dataFolder 'server.log') -RedirectStandardError (Join-Path $dataFolder 'server-error.log')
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
