<#
.SYNOPSIS
Turns on the Git hooks of this repository (scripts\hooks) for this clone.

.DESCRIPTION
The pre-commit hook blocks private files, .xlsx and .pdf files, and text that looks like a
key or password. Safe to run again.
#>
# Keep this file plain ASCII: Windows PowerShell 5.1 misreads UTF-8 without a byte-order mark.
[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

$current = & git -C $root config --local --get core.hooksPath
if ($current -and $current -ne 'scripts/hooks') {
    Write-Host "core.hooksPath is already set to '$current'. Remove it first: git config --local --unset core.hooksPath"
    exit 1
}
& git -C $root config --local core.hooksPath scripts/hooks
if ($LASTEXITCODE -ne 0) {
    Write-Host 'git config failed.'
    exit 1
}
Write-Host 'The pre-commit hook is active.'
