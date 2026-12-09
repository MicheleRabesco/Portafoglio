<#
.SYNOPSIS
    Gestione del versioning Semantic Versioning per Portafoglio.

.EXAMPLE
    .\scripts\version.ps1 -Action status
    .\scripts\version.ps1 -Action bump -Part patch
    .\scripts\version.ps1 -Action bump -Part minor -Commit -Tag
#>
param(
    [ValidateSet("status", "bump")]
    [string]$Action = "status",

    [ValidateSet("major", "minor", "patch")]
    [string]$Part = "patch",

    [switch]$Commit,
    [switch]$Tag
)

$ErrorActionPreference = "Stop"
$RepoRoot = Split-Path -Parent $PSScriptRoot
$VersionFile = Join-Path $RepoRoot "version.properties"
$ChangelogFile = Join-Path $RepoRoot "CHANGELOG.md"

if (-not (Test-Path $VersionFile)) {
    throw "File non trovato: $VersionFile"
}

function Read-VersionProps {
    $map = @{}
    Get-Content $VersionFile | ForEach-Object {
        if ($_ -match '^\s*([A-Z_]+)\s*=\s*(\d+)\s*$') {
            $map[$matches[1]] = [int]$matches[2]
        }
    }
    return $map
}

function Write-VersionProps($major, $minor, $patch, $code) {
    $content = @(
        "VERSION_MAJOR=$major"
        "VERSION_MINOR=$minor"
        "VERSION_PATCH=$patch"
        "VERSION_CODE=$code"
    ) -join "`r`n"
    Set-Content -Path $VersionFile -Value "$content`r`n" -NoNewline -Encoding UTF8
}

$props = Read-VersionProps
$major = $props["VERSION_MAJOR"]
$minor = $props["VERSION_MINOR"]
$patch = $props["VERSION_PATCH"]
$code = $props["VERSION_CODE"]

if ($Action -eq "status") {
    Write-Output "Portafoglio v$major.$minor.$patch (versionCode=$code)"
    exit 0
}

switch ($Part) {
    "major" { $major++; $minor = 0; $patch = 0 }
    "minor" { $minor++; $patch = 0 }
    "patch" { $patch++ }
}
$code++

$newVersion = "$major.$minor.$patch"
Write-VersionProps $major $minor $patch $code
Write-Output "Versione aggiornata: v$newVersion (versionCode=$code)"

if (Test-Path $ChangelogFile) {
    $today = Get-Date -Format "yyyy-MM-dd"
    $changelog = Get-Content $ChangelogFile -Raw -Encoding UTF8
    $unreleasedHeader = "## [Unreleased]"
    if ($changelog.Contains($unreleasedHeader) -and -not $changelog.Contains("## [$newVersion]")) {
        $replacement = "$unreleasedHeader`r`n`r`n## [$newVersion] - $today"
        $changelog = $changelog.Replace($unreleasedHeader, $replacement)
        Set-Content -Path $ChangelogFile -Value $changelog -NoNewline -Encoding UTF8
        Write-Output "Aggiornato CHANGELOG.md con sezione [$newVersion] - $today"
    }
}

if ($Commit) {
    Push-Location $RepoRoot
    try {
        git add version.properties CHANGELOG.md
        git commit -m "chore(release): v$newVersion (build $code)"
        if ($Tag) {
            git tag -a "v$newVersion" -m "Release v$newVersion (build $code)"
            Write-Output "Creato tag git v$newVersion"
        }
    } finally {
        Pop-Location
    }
} elseif ($Tag) {
    Write-Warning "Specifica anche -Commit per creare automaticamente il tag dopo il commit."
}
