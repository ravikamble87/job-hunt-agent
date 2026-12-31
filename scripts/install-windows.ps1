<#
.SYNOPSIS
Installs the app for you on this computer and starts it at every logon.

.DESCRIPTION
Builds the program if needed, copies it to %LOCALAPPDATA%\Programs\JobHuntAgent and makes two
shortcuts: one in the start menu, and one in the Startup folder. The private folder stays
where it is, in this repository. Needs no administrator rights. Run it again after an update.

.PARAMETER NoAutoStart
Without the shortcut in the Startup folder.

.PARAMETER SkipBuild
Installs the program that build-windows.ps1 has built before.
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param(
    [switch] $NoAutoStart,
    [switch] $SkipBuild,
    # The rest is for trying it out.
    [string] $InstallFolder = (Join-Path $env:LOCALAPPDATA 'Programs\JobHuntAgent'),
    [string] $StartMenuFolder = [Environment]::GetFolderPath('Programs'),
    [string] $StartupFolder = [Environment]::GetFolderPath('Startup')
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$image = Join-Path $root 'target\windows\JobHuntAgent'
$program = Join-Path $InstallFolder 'JobHuntAgent.exe'

function New-Shortcut([string] $Folder, [string] $Arguments) {
    $shortcut = (New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path $Folder 'Job Hunt Agent.lnk'))
    $shortcut.TargetPath = $program
    $shortcut.Arguments = $Arguments
    # The app looks for the folder "private" here.
    $shortcut.WorkingDirectory = $root
    $shortcut.Save()
}

try {
    if (-not (Test-Path -LiteralPath (Join-Path $root 'private\config\secrets.yaml'))) {
        throw 'private\config\secrets.yaml not found. Do the steps of "First-time setup" in the README first.'
    }
    # Not ended by force: it may be sending something.
    if (Get-Process -Name JobHuntAgent -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $program }) {
        throw 'The app is running. Right-click its icon next to the clock, choose Quit, and try again.'
    }
    if (-not $SkipBuild) {
        & (Join-Path $PSScriptRoot 'build-windows.ps1')
        if ($LASTEXITCODE -ne 0) {
            exit 1
        }
    }
    if (-not (Test-Path -LiteralPath (Join-Path $image 'JobHuntAgent.exe'))) {
        throw 'The program was not built yet. Run this script without -SkipBuild.'
    }
    if (Test-Path -LiteralPath $InstallFolder) {
        if (-not (Test-Path -LiteralPath $program)) {
            throw "$InstallFolder exists, but it is not this app. Nothing was changed."
        }
        Remove-Item -LiteralPath $InstallFolder -Recurse -Force
    }
    [void] (New-Item -ItemType Directory -Force -Path (Split-Path -Parent $InstallFolder))
    Copy-Item -LiteralPath $image -Destination $InstallFolder -Recurse
    New-Shortcut $StartMenuFolder ''
    if ($NoAutoStart) {
        Remove-Item -LiteralPath (Join-Path $StartupFolder 'Job Hunt Agent.lnk') -ErrorAction SilentlyContinue
        Write-Host 'Installed. Start it from the start menu: Job Hunt Agent.'
    }
    else {
        New-Shortcut $StartupFolder '--logon'
        Write-Host 'Installed. It starts at your next logon. To start it now: start menu, Job Hunt Agent.'
    }
    exit 0
}
catch {
    Write-Host "FAILED: $($_.Exception.Message)"
    exit 1
}
