<#
.SYNOPSIS
Opens the app's own Chrome profile, so that you can sign in to Google, LinkedIn and the job portals once.

.DESCRIPTION
This is a normal Chrome window without any automation. Sign in, then close the window. The
sign-ins stay in the profile (private\browser-profile), where the app finds them. The script
never sees a password.

.PARAMETER Portal
Only this portal, by its name in private\config\portals.yaml. Without it, Gmail and all enabled
portals open, one tab each.

.EXAMPLE
.\scripts\sign-in.ps1

.EXAMPLE
.\scripts\sign-in.ps1 -Portal naukri
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param([string] $Portal)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$private = Join-Path $root 'private'
$settingsFile = Join-Path $private 'config\settings.yaml'
$portalsFile = Join-Path $private 'config\portals.yaml'
if (-not (Test-Path -LiteralPath $portalsFile)) {
    Write-Host 'private\config\portals.yaml not found. Copy the folder private.example to private first.'
    exit 1
}
$profileFolder = Join-Path $private 'browser-profile'
if ((Test-Path -LiteralPath $settingsFile) -and
    ([IO.File]::ReadAllText($settingsFile) -match '(?m)^    browserProfile:\s*[''"]?([^''"#\r\n]+?)[''"]?\s*(#.*)?\r?$')) {
    $profileFolder = [IO.Path]::GetFullPath([IO.Path]::Combine($private, $Matches[1]))
}

# One entry starts at each "name:" and goes on to the next one.
$pages = [ordered] @{}
$entries = [IO.File]::ReadAllText($portalsFile) -replace '(?m)^\s*#.*$', '' -split '(?=\bname:)'
foreach ($entry in $entries) {
    if ($entry -match '^name:\s*([a-z0-9-]+)' ) {
        $name = $Matches[1]
        if ($entry -notmatch 'enabled:\s*false' -and $entry -match '\burl:\s*["'']?(https://[^"''\s,}]+)') {
            $pages[$name] = $Matches[1]
        }
    }
}
if ($Portal) {
    if (-not $pages.Contains($Portal)) {
        Write-Host "$Portal is not an enabled portal in portals.yaml. Known: $($pages.Keys -join ', ')"
        exit 1
    }
    $addresses = @($pages[$Portal])
}
else {
    # Google first, for "Sign in with Google" on the others.
    $addresses = @('https://mail.google.com') + @($pages.Values)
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
    Write-Host 'The profile is in use. Wait until the app is done, or close its Chrome window.'
    exit 1
}

# The profile holds sign-ins and must not get into git.
[void] (New-Item -ItemType Directory -Force -Path $profileFolder)
$ignore = Join-Path $profileFolder '.gitignore'
if (-not (Test-Path -LiteralPath $ignore)) {
    [IO.File]::WriteAllText($ignore, "*`n")
}

Write-Host 'Sign in on each tab of the window that opens. Then close the window.'
Start-Process -FilePath $chrome -Wait -ArgumentList (@("--user-data-dir=`"$profileFolder`"", '--no-first-run',
    '--no-default-browser-check') + $addresses)
Write-Host 'Done. The app will tell you if a sign-in is missing.'
