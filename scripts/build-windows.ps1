<#
.SYNOPSIS
Builds the app as a program of Windows, with its own Java inside.

.DESCRIPTION
The result is the folder target\windows\JobHuntAgent. If WiX is installed, an installer
(.exe) is built too. Needs a JDK 21 with jpackage.

.PARAMETER SkipBuild
Uses the jar that is already there.
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param([switch] $SkipBuild)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$jarName = 'job-hunt-agent-app-0.1.0-SNAPSHOT.jar'
$jar = Join-Path $root "job-hunt-agent-app\target\$jarName"
$target = Join-Path $root 'target\windows'

# Programs write warnings to stderr, which PowerShell 5.1 turns into errors under 'Stop'.
function Invoke-Program([string] $Program, [string[]] $Arguments) {
    $ErrorActionPreference = 'Continue'
    $output = & $Program @Arguments 2>&1 | ForEach-Object { "$_" }
    if ($LASTEXITCODE -ne 0) {
        throw "$Program failed:$([Environment]::NewLine)$(($output | Select-Object -Last 20) -join [Environment]::NewLine)"
    }
}

try {
    $jpackage = Get-Command jpackage -ErrorAction SilentlyContinue | Select-Object -First 1 -ExpandProperty Source
    if (-not $jpackage -and $env:JAVA_HOME) {
        $jpackage = Join-Path $env:JAVA_HOME 'bin\jpackage.exe'
    }
    if (-not $jpackage -or -not (Test-Path -LiteralPath $jpackage)) {
        throw 'jpackage not found. It is part of the JDK 21; set JAVA_HOME to its folder.'
    }
    if (-not $SkipBuild) {
        Write-Host 'Building the app...'
        Push-Location $root
        try {
            Invoke-Program (Join-Path $root 'mvnw.cmd') @('-B', '-q', '-pl', 'job-hunt-agent-app', '-am', 'package', '-DskipTests')
        }
        finally {
            Pop-Location
        }
    }
    if (-not (Test-Path -LiteralPath $jar)) {
        throw "Not found: $jar"
    }

    # Only what this script made itself is replaced.
    if (Test-Path -LiteralPath $target) {
        Remove-Item -LiteralPath $target -Recurse -Force
    }
    $jars = Join-Path $target 'jar'
    [void] (New-Item -ItemType Directory -Force -Path $jars)
    Copy-Item -LiteralPath $jar -Destination $jars

    Write-Host 'Packing it with its own Java...'
    $options = @('--name', 'JobHuntAgent', '--app-version', '1.0.0', '--icon', (Join-Path $PSScriptRoot 'app.ico'), '--dest', $target)
    # PostgreSQL rejects the time zone name that Java reports on Windows in India, hence UTC.
    Invoke-Program $jpackage ($options + @('--type', 'app-image', '--input', $jars, '--main-jar', $jarName,
            '--main-class', 'org.springframework.boot.loader.launch.JarLauncher',
            '--java-options', '-Duser.timezone=UTC', '--java-options', '-Dspring.profiles.active=desktop'))
    Remove-Item -LiteralPath $jars -Recurse -Force
    Write-Host "Done: $target\JobHuntAgent"

    if ((Get-Command candle -ErrorAction SilentlyContinue) -or (Get-Command wix -ErrorAction SilentlyContinue)) {
        Write-Host 'Building the installer...'
        Invoke-Program $jpackage ($options + @('--type', 'exe', '--app-image', (Join-Path $target 'JobHuntAgent'), '--win-per-user-install'))
        Write-Host "Done: the installer is in $target"
    }
    else {
        Write-Host 'WiX is not installed, so no installer (.exe) was built. scripts\install-windows.ps1 does not need it.'
    }
    exit 0
}
catch {
    Write-Host "FAILED: $($_.Exception.Message)"
    exit 1
}
