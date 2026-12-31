<#
.SYNOPSIS
Removes the installed app and its shortcuts.

.DESCRIPTION
The private folder, the database and this repository stay as they are.
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param(
    # For trying it out.
    [string] $InstallFolder = (Join-Path $env:LOCALAPPDATA 'Programs\JobHuntAgent'),
    [string] $StartMenuFolder = [Environment]::GetFolderPath('Programs'),
    [string] $StartupFolder = [Environment]::GetFolderPath('Startup')
)

$ErrorActionPreference = 'Stop'
$program = Join-Path $InstallFolder 'JobHuntAgent.exe'
try {
    if (Get-Process -Name JobHuntAgent -ErrorAction SilentlyContinue | Where-Object { $_.Path -eq $program }) {
        throw 'The app is running. Right-click its icon next to the clock, choose Quit, and try again.'
    }
    foreach ($folder in $StartMenuFolder, $StartupFolder) {
        Remove-Item -LiteralPath (Join-Path $folder 'Job Hunt Agent.lnk') -ErrorAction SilentlyContinue
    }
    if (Test-Path -LiteralPath $program) {
        Remove-Item -LiteralPath $InstallFolder -Recurse -Force
        Write-Host 'Removed. Your private folder and the database are still there.'
    }
    else {
        Write-Host 'The app is not installed.'
    }
    exit 0
}
catch {
    Write-Host "FAILED: $($_.Exception.Message)"
    exit 1
}
