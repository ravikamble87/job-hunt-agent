<#
.SYNOPSIS
Prepares the local PostgreSQL for the app: one user and two databases.

.DESCRIPTION
Uses the PostgreSQL that is already installed, and installs one only if there is none.
Creates the user jobhunt and the databases jobhuntagent and jobhuntagent_test, and writes
the connection into private\config\secrets.yaml. Safe to run again: what exists is kept.
Passwords are typed in here and are never shown, logged or passed as program arguments.

.EXAMPLE
powershell -ExecutionPolicy Bypass -File .\scripts\setup-postgres.ps1
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot
$settingsFile = Join-Path $root 'private\config\secrets.yaml'
$exampleFolder = Join-Path $root 'private.example'
$port = 5432
$appUser = 'jobhunt'
$databases = 'jobhuntagent', 'jobhuntagent_test'

function Test-Port([int] $Port) {
    $client = New-Object Net.Sockets.TcpClient
    try {
        $client.Connect('127.0.0.1', $Port)
        return $true
    }
    catch {
        return $false
    }
    finally {
        $client.Dispose()
    }
}

function Find-Psql {
    $command = Get-Command psql.exe -ErrorAction SilentlyContinue
    if ($command) {
        return $command.Source
    }
    Get-ChildItem (Join-Path $env:ProgramFiles 'PostgreSQL') -Directory -ErrorAction SilentlyContinue |
        Sort-Object { [int] ($_.Name -replace '\D.*$', '0') } -Descending |
        ForEach-Object { Join-Path $_.FullName 'bin\psql.exe' } |
        Where-Object { Test-Path -LiteralPath $_ } |
        Select-Object -First 1
}

function ConvertTo-Plain([Security.SecureString] $Secure) {
    $pointer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($Secure)
    try {
        return [Runtime.InteropServices.Marshal]::PtrToStringBSTR($pointer)
    }
    finally {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($pointer)
    }
}

# Null when the password can be used in SQL and YAML without any escaping, else the reason.
function Get-PasswordProblem([string] $Password) {
    if ($Password.Length -lt 12) { return 'It needs at least 12 characters.' }
    if ($Password -notmatch '^[\x21-\x7E]+$') { return 'Use only plain letters, digits and symbols, without spaces.' }
    if ($Password -match "['\\]" -or $Password.Contains('${')) { return 'It must not contain a single quote, a backslash or ${.' }
    if ($Password -like 'change-me*') { return 'It must not start with change-me.' }
    return $null
}

function Read-NewPassword {
    while ($true) {
        $first = ConvertTo-Plain (Read-Host "NEW password for the app user '$appUser' (at least 12 characters)" -AsSecureString)
        $problem = Get-PasswordProblem $first
        if ($problem) {
            Write-Host $problem
            continue
        }
        if ($first -ceq (ConvertTo-Plain (Read-Host 'The same password again' -AsSecureString))) {
            return $first
        }
        Write-Host 'The two passwords differ. Try again.'
    }
}

# The SQL goes through stdin and the password through the environment, because other programs
# can read the arguments of a process. Returns the output; the exit code is in $LASTEXITCODE.
function Invoke-Psql([string] $Psql, [int] $Port, [string] $User, [string] $Password, [string] $Database, [string] $Sql) {
    $ErrorActionPreference = 'Continue'
    $env:PGPASSWORD = $Password
    $env:PGCONNECT_TIMEOUT = '10'
    try {
        $Sql | & $Psql -X -q -t -A -w -v ON_ERROR_STOP=1 -h 127.0.0.1 -p $Port -U $User -d $Database -f - 2>&1 |
            ForEach-Object { "$_" }
    }
    finally {
        Remove-Item Env:PGPASSWORD, Env:PGCONNECT_TIMEOUT -ErrorAction SilentlyContinue
    }
}

function Test-Login([string] $Psql, [int] $Port, [string] $User, [string] $Password, [string] $Database) {
    [void] (Invoke-Psql $Psql $Port $User $Password $Database 'SELECT 1;')
    return $LASTEXITCODE -eq 0
}

# Creates what is missing. An empty password leaves an existing user as it is.
function Initialize-Database([string] $Psql, [int] $Port, [string] $AdminPassword, [string] $AppUser, [string] $AppPassword, [string[]] $Databases) {
    $exists = Invoke-Psql $Psql $Port 'postgres' $AdminPassword 'postgres' "SELECT 1 FROM pg_roles WHERE rolname = '$AppUser';"
    if ($AppPassword) {
        $verb = if ($exists) { 'ALTER' } else { 'CREATE' }
        # The first line keeps the password out of the server log, also if the command fails.
        $sql = "SET log_statement = 'none'; SET log_min_duration_statement = -1; SET log_min_error_statement = 'panic';`n" +
            "$verb ROLE $AppUser LOGIN PASSWORD '$AppPassword';"
        [void] (Invoke-Psql $Psql $Port 'postgres' $AdminPassword 'postgres' $sql)
        if ($LASTEXITCODE -ne 0) {
            throw "The user $AppUser could not be created or changed."
        }
        Write-Host $(if ($exists) { "User $AppUser exists: new password set." } else { "User $AppUser created." })
    }
    else {
        Write-Host "User $AppUser exists and its password works: kept."
    }
    foreach ($database in $Databases) {
        $owner = Invoke-Psql $Psql $Port 'postgres' $AdminPassword 'postgres' "SELECT pg_get_userbyid(datdba) FROM pg_database WHERE datname = '$database';"
        if (-not $owner) {
            $output = Invoke-Psql $Psql $Port 'postgres' $AdminPassword 'postgres' "CREATE DATABASE $database OWNER $AppUser ENCODING 'UTF8' TEMPLATE template0;"
            if ($LASTEXITCODE -ne 0) {
                throw "The database $database could not be created: $output"
            }
            Write-Host "Database $database created."
        }
        elseif ("$owner" -ne $AppUser) {
            throw "The database $database already exists but belongs to '$owner'. Nothing in it was changed."
        }
        else {
            Write-Host "Database $database exists: kept."
        }
    }
}

# Reads one value of the "database:" section, or returns null.
function Get-DatabaseSetting([string] $File, [string] $Name) {
    $inside = $false
    foreach ($line in [IO.File]::ReadAllLines($File)) {
        if ($line -match '^  \S' -and $line -notmatch '^  #') {
            $inside = $line -match '^  database:'
        }
        elseif ($inside -and $line -match ('^    ' + [regex]::Escape($Name) + ':\s*(.*?)\s*$')) {
            $value = $Matches[1]
            if ($value -match "^'(.*)'$") {
                return $Matches[1].Replace("''", "'")
            }
            return $value
        }
    }
    return $null
}

# Changes only the given values of the "database:" section; all other lines stay as they are.
function Set-DatabaseSettings([string] $File, [hashtable] $Values) {
    $text = [IO.File]::ReadAllText($File)
    $newline = if ($text.Contains("`r`n")) { "`r`n" } else { "`n" }
    $inside = $false
    $written = @()
    $lines = foreach ($line in ($text -split "`r?`n")) {
        if ($line -match '^  \S' -and $line -notmatch '^  #') {
            $inside = $line -match '^  database:'
        }
        if ($inside -and $line -match '^    ([A-Za-z]+):' -and $Values.ContainsKey($Matches[1])) {
            $name = $Matches[1]
            $written += $name
            "    ${name}: " + $Values[$name]
        }
        else {
            $line
        }
    }
    $missing = @($Values.Keys | Where-Object { $written -notcontains $_ })
    if ($missing) {
        throw "These settings were not found under 'database:' in ${File}: $($missing -join ', '). Compare it with private.example\config\secrets.yaml."
    }
    [IO.File]::WriteAllText($File, ($lines -join $newline), (New-Object Text.UTF8Encoding $false))
}

# The old database in Docker may hold the port. Its volume is kept. Without Docker: nothing to do.
function Stop-OldDatabase([string] $ComposeFile) {
    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        return
    }
    $ErrorActionPreference = 'Continue'
    $hadPassword = Test-Path Env:POSTGRES_PASSWORD
    if (-not $hadPassword) {
        # Compose refuses to read the file without a value; "down" does not use it.
        $env:POSTGRES_PASSWORD = 'dummy'
    }
    try {
        $containers = & docker compose -f $ComposeFile ps --all --quiet 2>$null
        if ($LASTEXITCODE -eq 0 -and $containers) {
            [void] (& docker compose -f $ComposeFile down 2>&1)
            Write-Host 'Stopped the old database in Docker.'
        }
    }
    finally {
        if (-not $hadPassword) {
            Remove-Item Env:POSTGRES_PASSWORD -ErrorAction SilentlyContinue
        }
    }
}

function Install-Postgres([string] $AdminPassword) {
    if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
        throw 'No PostgreSQL found, and winget is missing. Install PostgreSQL 15 yourself and run this again.'
    }
    # The installer reads the password from a file, which is deleted again right after.
    $options = Join-Path ([IO.Path]::GetTempPath()) ([IO.Path]::GetRandomFileName())
    try {
        [IO.File]::WriteAllText($options, "mode=unattended`nunattendedmodeui=none`nserverport=$port`nsuperpassword=$AdminPassword`n")
        & winget install --id PostgreSQL.PostgreSQL.15 --exact --silent --accept-package-agreements `
            --accept-source-agreements --override "--optionfile `"$options`""
        if ($LASTEXITCODE -ne 0) {
            throw "winget could not install PostgreSQL (exit code $LASTEXITCODE)."
        }
    }
    finally {
        Remove-Item -LiteralPath $options -Force -ErrorAction SilentlyContinue
    }
}

$adminPassword = $null
$appPassword = $null
try {
    Stop-OldDatabase (Join-Path $root 'deploy\docker-compose.yaml')

    $psql = Find-Psql
    $service = @(Get-Service 'postgresql*' -ErrorAction SilentlyContinue)
    $listening = Test-Port $port
    if (-not $psql -and -not $service -and -not $listening) {
        Write-Host 'No PostgreSQL found. PostgreSQL 15 will be installed.'
        $adminPassword = ConvertTo-Plain (Read-Host "Choose a password for the superuser 'postgres'" -AsSecureString)
        Install-Postgres $adminPassword
        $psql = Find-Psql
        $listening = Test-Port $port
    }
    if (-not $psql) {
        throw "psql.exe was not found on the PATH or in $env:ProgramFiles\PostgreSQL."
    }
    if (-not $listening) {
        throw "PostgreSQL is installed but does not answer on port $port. Start its service ($($service.Name -join ', ')) and run this again."
    }

    if (-not $adminPassword) {
        $adminPassword = ConvertTo-Plain (Read-Host "Password of the existing superuser 'postgres'" -AsSecureString)
    }
    $version = Invoke-Psql $psql $port 'postgres' $adminPassword 'postgres' 'SHOW server_version;'
    if ($LASTEXITCODE -ne 0) {
        throw "Could not sign in as postgres: $version"
    }
    Write-Host "Using existing PostgreSQL $(("$version" -split '[. ]')[0])."

    if (-not (Test-Path -LiteralPath $settingsFile)) {
        # Only what is missing, so that nothing of the user is ever replaced.
        foreach ($item in Get-ChildItem -LiteralPath $exampleFolder -Recurse -File) {
            $target = Join-Path (Join-Path $root 'private') $item.FullName.Substring($exampleFolder.Length + 1)
            if (-not (Test-Path -LiteralPath $target)) {
                [void] (New-Item -ItemType Directory -Force -Path (Split-Path -Parent $target))
                Copy-Item -LiteralPath $item.FullName -Destination $target
            }
        }
        Write-Host 'Created the folder private from private.example.'
    }

    # On a repeated run the stored password usually still works; then there is nothing to ask.
    # Checked against the "postgres" database, because the app's own ones may not exist yet.
    $stored = Get-DatabaseSetting $settingsFile 'password'
    $storedWorks = $stored -and $stored -ne 'change-me' -and
        (Get-DatabaseSetting $settingsFile 'username') -eq $appUser -and
        (Test-Login $psql $port $appUser $stored 'postgres')
    if (-not $storedWorks) {
        $appPassword = Read-NewPassword
    }
    Initialize-Database $psql $port $adminPassword $appUser $appPassword $databases

    $values = @{
        'url'      = "jdbc:postgresql://localhost:$port/$($databases[0])"
        'username' = $appUser
        'testUrl' = "jdbc:postgresql://localhost:$port/$($databases[1])"
    }
    if ($appPassword) {
        $values['password'] = "'$appPassword'"
    }
    Set-DatabaseSettings $settingsFile $values

    $final = Get-DatabaseSetting $settingsFile 'password'
    foreach ($database in $databases) {
        if (-not (Test-Login $psql $port $appUser $final $database)) {
            throw "The user $appUser cannot sign in to $database."
        }
    }
    Write-Host ''
    Write-Host 'Done. Both databases can be reached, and the connection is in private\config\secrets.yaml.'
    exit 0
}
catch {
    Write-Host "FAILED: $($_.Exception.Message)"
    exit 1
}
finally {
    $adminPassword = $null
    $appPassword = $null
}
