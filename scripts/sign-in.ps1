<#
.SYNOPSIS
Opens the app's own Chrome profile, so that you can sign in to a job portal once.

.DESCRIPTION
This is a normal Chrome window without any automation. Sign in, then close the window. The
sign-in stays in the profile (private\chrome-profile), where the app finds it. The script
never sees a password.

.PARAMETER Portal
The portal to sign in to.

.EXAMPLE
.\scripts\sign-in.ps1
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param(
    [ValidateSet('naukri')]
    [string] $Portal = 'naukri'
)

$ErrorActionPreference = 'Stop'
$pages = @{ naukri = 'https://www.naukri.com/nlogin/login' }

$root = Split-Path -Parent $PSScriptRoot
$settingsFile = Join-Path $root 'private\settings.yaml'
$private = Join-Path $root 'private'
$profileFolder = Join-Path $private 'chrome-profile'
if ((Test-Path -LiteralPath $settingsFile) -and
    ([IO.File]::ReadAllText($settingsFile) -match '(?m)^    chrome-profile:\s*[''"]?([^''"#\r\n]+?)[''"]?\s*(#.*)?\r?$')) {
    $profileFolder = [IO.Path]::GetFullPath([IO.Path]::Combine($private, $Matches[1]))
}

$chrome = @("$env:ProgramFiles\Google\Chrome\Application\chrome.exe",
    "${env:ProgramFiles(x86)}\Google\Chrome\Application\chrome.exe",
    "$env:LOCALAPPDATA\Google\Chrome\Application\chrome.exe") |
    Where-Object { Test-Path -LiteralPath $_ } | Select-Object -First 1
if (-not $chrome) {
    Write-Host 'Google Chrome is not installed.'
    exit 1
}

# Chrome allows one window per profile; a second one would only open a tab in the app's window.
$inUse = Get-CimInstance Win32_Process -Filter "Name = 'chrome.exe'" |
    Where-Object { $_.CommandLine -and $_.CommandLine.Contains($profileFolder) }
if ($inUse) {
    Write-Host 'The profile is in use. Wait until the app is done on the portal, or close its Chrome window.'
    exit 1
}

# The profile will hold a sign-in and must not get into git.
[void] (New-Item -ItemType Directory -Force -Path $profileFolder)
$ignore = Join-Path $profileFolder '.gitignore'
if (-not (Test-Path -LiteralPath $ignore)) {
    [IO.File]::WriteAllText($ignore, "*`n")
}

Write-Host "Sign in to $Portal in the window that opens. Then close the window."
Start-Process -FilePath $chrome -Wait -ArgumentList "--user-data-dir=`"$profileFolder`"", '--no-first-run',
    '--no-default-browser-check', $pages[$Portal]
Write-Host 'Done. The app will tell you if the sign-in did not work.'
