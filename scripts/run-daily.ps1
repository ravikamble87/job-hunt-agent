<#
.SYNOPSIS
Starts the app if needed and triggers today's run.

.DESCRIPTION
Run it again after a failure to resume today's run. Settings come from deploy\.env
(see deploy\.env.example); the log is in %LOCALAPPDATA%\job-hunt-agent.
Exit code 0: the run was started, resumed or already exists. 1: something went wrong.

.PARAMETER Mode
Full runs all eight steps; ActiveOnly checks only processes that are already active.

.PARAMETER TriggerType
Only MANUAL resumes an unfinished run. LOGON and SCHEDULE are for Task Scheduler, later.

.PARAMETER NoBrowser
Does not open the run viewer in the default browser.

.EXAMPLE
.\scripts\run-daily.ps1

.EXAMPLE
.\scripts\run-daily.ps1 -Mode ActiveOnly
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param(
    [ValidateSet('Full', 'ActiveOnly')]
    [string] $Mode = 'Full',

    [ValidateSet('MANUAL', 'LOGON', 'SCHEDULE')]
    [string] $TriggerType = 'MANUAL',

    [ValidateRange(10, 1800)]
    [int] $TimeoutSeconds = 180,

    [string] $EnvFile,

    [switch] $NoBrowser
)

$ErrorActionPreference = 'Stop'
# The progress bar of Invoke-RestMethod only flickers here.
$ProgressPreference = 'SilentlyContinue'

$root = Split-Path -Parent $PSScriptRoot
$composeFile = Join-Path $root 'deploy\docker-compose.yaml'
if (-not $EnvFile) {
    $EnvFile = Join-Path $root 'deploy\.env'
}
$logFolder = Join-Path $env:LOCALAPPDATA 'job-hunt-agent'
$logFile = Join-Path $logFolder 'run-daily.log'

function Write-Log([string] $Message) {
    Write-Host $Message
    $line = '{0} {1}' -f (Get-Date -Format 'yyyy-MM-dd HH:mm:ss'), $Message
    [IO.File]::AppendAllText($logFile, $line + [Environment]::NewLine)
}

function Read-EnvFile([string] $Path) {
    $values = @{}
    foreach ($line in [IO.File]::ReadAllLines($Path)) {
        if ($line -match '^\s*([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*?)\s*$') {
            $values[$Matches[1]] = $Matches[2].Trim('"', "'")
        }
    }
    return $values
}

# Returns the output as lines; the exit code is in $LASTEXITCODE. Docker reports progress on
# stderr, which PowerShell 5.1 turns into errors that would end the script under 'Stop'.
function Invoke-Docker([string[]] $Arguments) {
    $ErrorActionPreference = 'Continue'
    & docker @Arguments 2>&1 | ForEach-Object { "$_" }
}

function Invoke-Compose([string[]] $Arguments) {
    Invoke-Docker (@('compose', '--env-file', $EnvFile, '-f', $composeFile) + $Arguments)
}

function Wait-ForHealth([string] $BaseUrl) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    while ((Get-Date) -lt $deadline) {
        try {
            $health = Invoke-RestMethod -Uri "$BaseUrl/actuator/health" -TimeoutSec 5
            if ($health.status -eq 'UP') {
                return
            }
        }
        catch {
            # Not ready yet. If the container is gone, waiting longer does not help.
            $running = Invoke-Compose @('ps', '--status', 'running', '--quiet', 'app')
            if (-not $running) {
                $output = (Invoke-Compose @('logs', '--no-log-prefix', '--tail', '25', 'app')) -join [Environment]::NewLine
                # Spring Boot explains known problems in a block after this line.
                $output = ($output -split 'APPLICATION FAILED TO START\s+\*+\s+')[-1].Trim()
                throw "The app stopped while starting:$([Environment]::NewLine)$output"
            }
        }
        Start-Sleep -Seconds 2
    }
    throw "The app was not ready after $TimeoutSeconds seconds."
}

[void] (New-Item -ItemType Directory -Force -Path $logFolder)
try {
    if (-not (Test-Path -LiteralPath $EnvFile)) {
        throw "$EnvFile not found. Copy deploy\.env.example to deploy\.env and fill it in."
    }
    $settings = Read-EnvFile $EnvFile
    foreach ($name in 'POSTGRES_PASSWORD', 'TRACKER_DIR', 'TRACKER_FILE', 'PROFILE_CONFIG_DIR',
            'GOOGLE_CLIENT_ID', 'GOOGLE_CLIENT_SECRET', 'ALLOWED_EMAIL', 'RUN_TRIGGER_TOKEN') {
        if (-not $settings[$name]) {
            throw "$name is not set in $EnvFile (see deploy\.env.example)."
        }
    }
    # Docker would create a missing folder, empty, instead of failing.
    foreach ($name in 'TRACKER_DIR', 'PROFILE_CONFIG_DIR') {
        if (-not (Test-Path -LiteralPath $settings[$name] -PathType Container)) {
            throw "$name points to a folder that does not exist: $($settings[$name])"
        }
    }

    [void] (Invoke-Docker @('info'))
    if ($LASTEXITCODE -ne 0) {
        throw 'Docker is not running. Start Docker Desktop and try again.'
    }

    Write-Log 'Starting the app (the first build takes a few minutes)...'
    # Building every time keeps the container in step with the code; without changes it takes seconds.
    $output = Invoke-Compose @('up', '--detach', '--build', 'app')
    if ($LASTEXITCODE -ne 0) {
        throw "docker compose failed:$([Environment]::NewLine)$(($output | Select-Object -Last 25) -join [Environment]::NewLine)"
    }

    $port = if ($settings['APP_HOST_PORT']) { $settings['APP_HOST_PORT'] } else { '8080' }
    $baseUrl = "http://127.0.0.1:$port"
    Wait-ForHealth $baseUrl

    $headers = @{ 'X-Run-Trigger-Token' = $settings['RUN_TRIGGER_TOKEN'] }
    $apiMode = if ($Mode -eq 'Full') { 'FULL' } else { 'ACTIVE_ONLY' }
    $run = Invoke-RestMethod -Method Post -Headers $headers -TimeoutSec 30 `
        -Uri "$baseUrl/api/runs/trigger?type=$TriggerType&mode=$apiMode"

    if ($run.resumed) {
        Write-Log "Run $($run.runId) for $($run.runDate) resumed."
    }
    elseif ($run.status -eq 'RUNNING') {
        Write-Log "Run $($run.runId) for $($run.runDate) started ($apiMode)."
    }
    else {
        Write-Log "Nothing started: run $($run.runId) for $($run.runDate) already exists."
    }
    # Not 127.0.0.1: Google only accepts the host name in the registered redirect URI.
    $viewerUrl = "http://localhost:$port/run/today"
    Write-Log "Watch the run at $viewerUrl"
    if (-not $NoBrowser) {
        try {
            Start-Process $viewerUrl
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
