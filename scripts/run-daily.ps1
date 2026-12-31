<#
.SYNOPSIS
Starts the app if needed and triggers today's run. Needs no Docker.

.DESCRIPTION
Checks PostgreSQL, builds and starts the app in the background, triggers the run and opens
the start page. A normal window is enough; no administrator rights are needed. Run it again after a failure to resume today's run. Settings come from
private\config; the logs are in %LOCALAPPDATA%\job-hunt-agent.
Exit code 0: the run was started, resumed or already exists. 1: something went wrong.

.PARAMETER TriggerType
Only MANUAL resumes an unfinished run. LOGON and SCHEDULE are for Task Scheduler, later.

.PARAMETER NoBrowser
Does not open the start page in the default browser.

.PARAMETER Stop
Only stops the app that this script started. Do this after changing settings or code.

.EXAMPLE
.\scripts\run-daily.ps1

.EXAMPLE
.\scripts\run-daily.ps1 -Stop
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param(
    [ValidateSet('MANUAL', 'LOGON', 'SCHEDULE')]
    [string] $TriggerType = 'MANUAL',

    [ValidateRange(10, 1800)]
    [int] $TimeoutSeconds = 120,

    [switch] $NoBrowser,

    [switch] $Stop
)

$ErrorActionPreference = 'Stop'
# The progress bar of Invoke-RestMethod only flickers here.
$ProgressPreference = 'SilentlyContinue'

$root = Split-Path -Parent $PSScriptRoot
$configFolder = Join-Path $root 'private\config'
$jar = Join-Path $root 'job-hunt-agent-app\target\job-hunt-agent-app-0.1.0-SNAPSHOT.jar'
$logFolder = Join-Path $env:LOCALAPPDATA 'job-hunt-agent'
$logFile = Join-Path $logFolder 'run-daily.log'
$appLog = Join-Path $logFolder 'app.log'
$pidFile = Join-Path $logFolder 'app.pid'

function Write-Log([string] $Message) {
    Write-Host $Message
    $line = '{0} {1}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Message
    [IO.File]::AppendAllText($logFile, $line + [Environment]::NewLine)
}

# Reads "section: name: value" from a settings file. Like in the app, an environment
# variable such as JOBHUNT_SERVER_PORT wins.
function Get-Setting([string] $File, [string] $Section, [string] $Name) {
    $override = [Environment]::GetEnvironmentVariable(('JOBHUNT_{0}_{1}' -f $Section, $Name).ToUpperInvariant())
    if ($override) {
        return $override
    }
    $inside = $false
    foreach ($line in [IO.File]::ReadAllLines((Join-Path $configFolder $File))) {
        if ($line -match '^  [^\s#]') {
            $inside = $line -match "^  ${Section}:"
        }
        elseif ($inside -and $line -match "^    ${Name}:\s*(.*?)\s*$") {
            $value = $Matches[1]
            if ($value -match "^'(.*)'`$") {
                return $Matches[1].Replace("''", "'")
            }
            if ($value -match '^"(.*)"$') {
                return $Matches[1]
            }
            return ($value -replace '\s+#.*$', '')
        }
    }
    return $null
}

function Test-Port([string] $HostName, [int] $Port) {
    $client = New-Object Net.Sockets.TcpClient
    try {
        $client.Connect($HostName, $Port)
        return $true
    }
    catch {
        return $false
    }
    finally {
        $client.Dispose()
    }
}

function Test-Healthy([string] $BaseUrl) {
    try {
        return (Invoke-RestMethod -Uri "$BaseUrl/actuator/health" -TimeoutSec 5).status -eq 'UP'
    }
    catch {
        return $false
    }
}

# The app this script started, or nothing. Windows reuses process ids, so the command line
# has to match too.
function Get-StartedApp {
    if (-not (Test-Path -LiteralPath $pidFile)) {
        return
    }
    $id = [int] [IO.File]::ReadAllText($pidFile)
    Get-CimInstance Win32_Process -Filter "ProcessId = $id" |
        Where-Object { $_.CommandLine -and $_.CommandLine.Contains($jar) }
}

# Windows hides the command line of a program that was started as administrator.
function Test-StartedAsAdministrator {
    if (-not (Test-Path -LiteralPath $pidFile)) {
        return $false
    }
    $id = [int] [IO.File]::ReadAllText($pidFile)
    [bool] (Get-CimInstance Win32_Process -Filter "ProcessId = $id AND Name = 'java.exe'" |
        Where-Object { -not $_.CommandLine })
}

# A window of sign-in.ps1 that is still open. Chrome allows one window per profile, so no agent
# could open its own. The window of the app itself has "remote-debugging" in its command line.
function Test-SignInWindow {
    $private = Join-Path $root 'private'
    $folder = Get-Setting 'settings.yaml' 'paths' 'browserProfile'
    if (-not $folder) {
        $folder = 'browser-profile'
    }
    $folder = [IO.Path]::GetFullPath([IO.Path]::Combine($private, $folder))
    [bool] (Get-CimInstance Win32_Process -Filter "Name = 'chrome.exe'" |
        Where-Object { $_.CommandLine -and $_.CommandLine.Contains($folder) -and
            $_.CommandLine -notmatch '--type=|--remote-debugging' })
}

function Stop-App {
    $app = Get-StartedApp
    if ($app) {
        Stop-Process -Id $app.ProcessId -Force
        Wait-Process -Id $app.ProcessId -Timeout 30 -ErrorAction SilentlyContinue
        Write-Log 'The app was stopped.'
    }
    elseif (Test-StartedAsAdministrator) {
        # The file with the process id stays, for the next attempt.
        throw 'The app was started from an administrator window. Run this command again in such a window.'
    }
    else {
        Write-Log 'No app started by this script is running.'
    }
    Remove-Item -LiteralPath $pidFile -ErrorAction SilentlyContinue
}

# Maven writes warnings to stderr, which PowerShell 5.1 turns into errors under 'Stop'.
function Invoke-Build {
    $ErrorActionPreference = 'Continue'
    Push-Location $root
    try {
        $output = & .\mvnw.cmd -B -q -pl job-hunt-agent-app -am package -DskipTests 2>&1 | ForEach-Object { "$_" }
        if ($LASTEXITCODE -ne 0) {
            throw "The build failed:$([Environment]::NewLine)$(($output | Select-Object -Last 20) -join [Environment]::NewLine)"
        }
    }
    finally {
        Pop-Location
    }
}

function Start-App([string] $BaseUrl) {
    # PostgreSQL rejects the time zone name that Java reports on Windows in India, hence UTC.
    $app = Start-Process java -PassThru -WindowStyle Hidden -WorkingDirectory $root `
        -ArgumentList '-Duser.timezone=UTC', '-jar', "`"$jar`"" `
        -RedirectStandardOutput $appLog -RedirectStandardError "$appLog.err"
    # Reading the handle now keeps the exit state available later.
    [void] $app.Handle
    [IO.File]::WriteAllText($pidFile, "$($app.Id)")
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        if (Test-Healthy $BaseUrl) {
            return
        }
        if ($app.HasExited) {
            # Spring Boot explains known problems in a block after this line.
            $output = [IO.File]::ReadAllText($appLog) + [IO.File]::ReadAllText("$appLog.err")
            $output = ($output -split 'APPLICATION FAILED TO START\s+\*+\s+')[-1].Trim()
            $output = (($output -split "`r?`n") | Select-Object -Last 25) -join [Environment]::NewLine
            throw "The app stopped while starting:$([Environment]::NewLine)$output"
        }
        Start-Sleep -Seconds 1
    }
    throw "The app was not ready after $TimeoutSeconds seconds. See $appLog"
}

[void] (New-Item -ItemType Directory -Force -Path $logFolder)
try {
    if ($Stop) {
        Stop-App
        exit 0
    }
    if (-not (Test-Path -LiteralPath (Join-Path $configFolder 'secrets.yaml'))) {
        throw 'private\config\secrets.yaml not found. Run scripts\setup-postgres.ps1 first; it creates the folder.'
    }
    if (Test-SignInWindow) {
        throw 'The Chrome window for signing in is still open. Close the whole window, then run this command again. Nothing was started.'
    }
    $port = Get-Setting 'settings.yaml' 'server' 'port'
    if (-not $port) {
        $port = '8080'
    }
    $baseUrl = "http://127.0.0.1:$port"

    if (Test-Healthy $baseUrl) {
        Write-Log 'The app is already running.'
    }
    else {
        if ((Get-Setting 'secrets.yaml' 'database' 'url') -notmatch '^jdbc:postgresql://([^:/?]+)(?::(\d+))?/') {
            throw 'jobhunt.database.url in private\config\secrets.yaml is missing or not a PostgreSQL address.'
        }
        $databaseHost = $Matches[1]
        $databasePort = if ($Matches[2]) { [int] $Matches[2] } else { 5432 }
        if (-not (Test-Port $databaseHost $databasePort)) {
            throw "PostgreSQL does not answer on ${databaseHost}:$databasePort. Start its Windows service (postgresql-x64-15) and try again."
        }
        Write-Log 'Building the app...'
        Invoke-Build
        Write-Log 'Starting the app...'
        Start-App $baseUrl
    }

    $headers = @{ 'X-Run-Trigger-Token' = (Get-Setting 'secrets.yaml' 'login' 'runTriggerToken') }
    $run = Invoke-RestMethod -Method Post -Headers $headers -TimeoutSec 30 `
        -Uri "$baseUrl/api/runs/trigger?type=$TriggerType"

    if ($run.resumed) {
        Write-Log "Run $($run.runId) for $($run.runDate) resumed."
    }
    elseif ($run.status -eq 'RUNNING') {
        Write-Log "Run $($run.runId) for $($run.runDate) started."
    }
    else {
        Write-Log "Nothing started: run $($run.runId) for $($run.runDate) already exists."
    }
    # Not 127.0.0.1: Google only accepts the host name in the registered redirect URI.
    $startUrl = "http://localhost:$port/"
    Write-Log "Open $startUrl"
    if (-not $NoBrowser) {
        try {
            Start-Process $startUrl
        }
        catch {
            # The run itself is fine, and the address is printed above.
            Write-Log "Could not open the browser: $($_.Exception.Message)"
        }
    }
    exit 0
}
catch {
    Write-Log "FAILED: $($_.Exception.Message)"
    exit 1
}
