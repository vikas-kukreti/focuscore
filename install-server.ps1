<#
.SYNOPSIS
FocusCore sync server one-line installer for Windows x64.

.DESCRIPTION
Downloads fcs-windows-amd64.exe and focuscore-server-SHA256SUMS from the same
GitHub release, verifies the SHA-256 checksum, installs fcs.exe into
%LOCALAPPDATA%\FocusCore\bin without administrator rights, updates the user
PATH, and runs `fcs install --yes`.

.PARAMETER NoAutostart
Do not configure login autostart (HKCU Run).

.PARAMETER Bind
Bind address to configure (default: 0.0.0.0:5123, or random free port if busy).

.PARAMETER Version
Install a specific release tag (e.g. v0.3.15).

.PARAMETER Help
Show help and exit.
#>
[CmdletBinding()]
param(
    [switch]$NoAutostart,
    [string]$Bind = "",
    [string]$Version = "",
    [switch]$Help
)

Set-StrictMode -Version Latest
$ErrorActionPreference = "Stop"

if ($Help) {
    @"
FocusCore Sync Server Installer (Windows x64)

Usage:
  .\install-server.ps1 [-NoAutostart] [-Bind <addr>] [-Version <tag>] [-Help]

One-line install:
  irm https://github.com/vikas-kukreti/focuscore/releases/latest/download/install-server.ps1 | iex
"@ | Write-Host
    return
}

function Enable-ModernTls {
    try {
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor 3072 -bor 12288
    } catch {
        [Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor 3072
    }
}

function Assert-WindowsX64 {
    $arch = $env:PROCESSOR_ARCHITECTURE
    $wow64 = $env:PROCESSOR_ARCHITEW6432
    if ($arch -ne "AMD64" -and $wow64 -ne "AMD64") {
        throw "Unsupported Windows architecture ($arch). FocusCore sync server builds currently target Windows x64 (amd64)."
    }
}

function Resolve-DownloadBase {
    param(
        [string]$ReleasesUrl,
        [string]$RequestedVersion
    )
    $base = $ReleasesUrl.TrimEnd('/')
    if (-not [string]::IsNullOrWhiteSpace($RequestedVersion)) {
        $tag = $RequestedVersion.Trim()
        if (-not $tag.StartsWith("v")) {
            $tag = "v$tag"
        }
        return "$base/download/$tag"
    }

    $req = [System.Net.HttpWebRequest]::Create("$base/latest")
    $req.Method = "HEAD"
    $req.AllowAutoRedirect = $false
    $req.UserAgent = "focuscore-installer"
    $resp = $null
    try {
        $resp = $req.GetResponse()
    } catch [System.Net.WebException] {
        $resp = $_.Exception.Response
        if (-not $resp) { throw }
    }
    try {
        $loc = $resp.Headers["Location"]
        if ($loc) {
            $uri = [Uri]::new([Uri]::new("$base/latest"), $loc)
            $tag = $uri.AbsolutePath.TrimEnd('/').Split('/')[-1]
            if ($tag -and $tag -ne "latest") {
                return "$base/download/$tag"
            }
        }
    } finally {
        if ($resp) { $resp.Close() }
    }
    return "$base/latest/download"
}

function Get-ExpectedSha256 {
    param(
        [string]$SumsPath,
        [string]$AssetName
    )
    foreach ($line in Get-Content -Path $SumsPath) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith("#")) { continue }
        $parts = @($trimmed -split "\s+", 2)
        if ($parts.Count -lt 2) { continue }
        $hash = $parts[0].Trim().ToLowerInvariant()
        $file = [System.IO.Path]::GetFileName($parts[1].Trim().TrimStart('*'))
        if ($file -eq $AssetName) {
            return $hash
        }
    }
    return ""
}

function Ensure-UserPath {
    param([string]$BinDir)
    $normalized = $BinDir.TrimEnd('\')
    $userPath = [Environment]::GetEnvironmentVariable("Path", "User")
    $entries = @()
    if ($userPath) {
        $entries = @($userPath -split ";" | Where-Object { $_ -and $_.Trim() -ne "" })
    }
    $alreadyInUserPath = $false
    foreach ($entry in $entries) {
        if ($entry.Trim().TrimEnd('\') -ieq $normalized) {
            $alreadyInUserPath = $true
            break
        }
    }
    if (-not $alreadyInUserPath) {
        $newPath = if ($entries.Count -gt 0) { ($entries + $BinDir) -join ";" } else { $BinDir }
        [Environment]::SetEnvironmentVariable("Path", $newPath, "User")
        Write-Host "Added $BinDir to your user PATH."
    }

    $procEntries = @($env:Path -split ";" | Where-Object { $_ -and $_.Trim() -ne "" })
    $inProc = $false
    foreach ($entry in $procEntries) {
        if ($entry.Trim().TrimEnd('\') -ieq $normalized) {
            $inProc = $true
            break
        }
    }
    if (-not $inProc) {
        $env:Path = "$BinDir;$env:Path"
    }
}

Assert-WindowsX64
Enable-ModernTls

$assetName = "fcs-windows-amd64.exe"
$releasesUrl = if ($env:FOCUSCORE_RELEASES_URL) { $env:FOCUSCORE_RELEASES_URL } else { "https://github.com/vikas-kukreti/focuscore/releases" }
$dlBase = Resolve-DownloadBase -ReleasesUrl $releasesUrl -RequestedVersion $Version

$tmpDir = Join-Path ([System.IO.Path]::GetTempPath()) ("fcs-install-" + [Guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Path $tmpDir -Force | Out-Null

try {
    $sumsTmp = Join-Path $tmpDir "focuscore-server-SHA256SUMS"
    $binTmp = Join-Path $tmpDir $assetName

    Write-Host "Downloading $assetName and checksums..."
    Invoke-WebRequest -UseBasicParsing -Uri "$dlBase/focuscore-server-SHA256SUMS" -OutFile $sumsTmp
    Invoke-WebRequest -UseBasicParsing -Uri "$dlBase/$assetName" -OutFile $binTmp

    $expectedSha = Get-ExpectedSha256 -SumsPath $sumsTmp -AssetName $assetName
    if ($expectedSha -notmatch "^[0-9a-f]{64}$") {
        throw "Valid SHA-256 entry for $assetName not found in focuscore-server-SHA256SUMS."
    }
    $actualSha = (Get-FileHash -Path $binTmp -Algorithm SHA256).Hash.ToLowerInvariant()
    if ($actualSha -ne $expectedSha) {
        throw "SHA-256 checksum mismatch for $assetName (expected $expectedSha, got $actualSha)."
    }
    Write-Host "Checksum verified ($($actualSha.Substring(0, 12))...)."

    $localAppData = $env:LOCALAPPDATA
    if (-not $localAppData) {
        $localAppData = [Environment]::GetFolderPath("LocalApplicationData")
    }
    $installDir = Join-Path $localAppData "FocusCore\bin"
    New-Item -ItemType Directory -Path $installDir -Force | Out-Null
    $installPath = Join-Path $installDir "fcs.exe"

    if (Test-Path $installPath) {
        try {
            & $installPath stop | Out-Null
        } catch {
            # Ignore if not running.
        }
    }

    Move-Item -Path $binTmp -Destination $installPath -Force
    Write-Host "Installed fcs to $installPath."

    Ensure-UserPath -BinDir $installDir

    $installArgs = @("install", "--yes")
    if ($NoAutostart) {
        $installArgs += "--no-autostart"
    }
    if (-not [string]::IsNullOrWhiteSpace($Bind)) {
        $installArgs += @("--bind", $Bind)
    }

    & $installPath @installArgs
    if ($LASTEXITCODE -ne 0) {
        throw "fcs install failed with exit code $LASTEXITCODE."
    }

    Write-Host ""
    Write-Host "Note: If Windows Defender Firewall prompts on first run, allow access on Private"
    Write-Host "networks so other devices on your LAN can sync. Open a new terminal if 'fcs' is"
    Write-Host "not yet recognized in an existing shell."
} finally {
    if (Test-Path $tmpDir) {
        Remove-Item -Path $tmpDir -Recurse -Force -ErrorAction SilentlyContinue
    }
}
