$ErrorActionPreference = "Stop"

$scriptDir = Split-Path -Parent $MyInvocation.MyCommand.Path
$envFile = Join-Path $scriptDir ".env"

$pgHost = if ($env:MEDICHANNEL_PG_IT_HOST) { $env:MEDICHANNEL_PG_IT_HOST } else { "localhost" }
$pgPort = if ($env:MEDICHANNEL_PG_IT_PORT) { $env:MEDICHANNEL_PG_IT_PORT } else { "5432" }
$pgUser = $env:MEDICHANNEL_PG_IT_USERNAME
$pgPassword = $env:MEDICHANNEL_PG_IT_PASSWORD

if ((-not $pgUser -or -not $pgPassword) -and (Test-Path $envFile)) {
    Get-Content $envFile | ForEach-Object {
        if ($_ -match '^([^#=]+)=(.*)$') {
            $k = $matches[1].Trim()
            $v = $matches[2].Trim()
            if ($k -eq "DB_USERNAME" -and -not $pgUser) { $pgUser = $v }
            if ($k -eq "DB_PASSWORD" -and -not $pgPassword) { $pgPassword = $v }
        }
    }
}

if (-not $pgUser -or -not $pgPassword) {
    throw "PostgreSQL credentials not found. Set MEDICHANNEL_PG_IT_USERNAME/MEDICHANNEL_PG_IT_PASSWORD or configure backend/.env."
}

$psql = Get-ChildItem "C:\Program Files\PostgreSQL\*\bin\psql.exe" -ErrorAction SilentlyContinue |
    Sort-Object FullName -Descending |
    Select-Object -First 1
if (-not $psql) {
    $psqlCmd = Get-Command psql -ErrorAction SilentlyContinue
    if ($psqlCmd) {
        $psqlPath = $psqlCmd.Source
    } else {
        throw "psql.exe was not found on this machine."
    }
} else {
    $psqlPath = $psql.FullName
}

$suffix = (Get-Date -Format "yyyyMMddHHmmss") + "_" + (Get-Random -Minimum 1000 -Maximum 9999)
$disposableDb = "medichannel_ct11_it_$suffix"

$env:PGPASSWORD = $pgPassword
$exitCode = 1

try {
    Write-Output "Creating disposable PostgreSQL database: $disposableDb (medichannel_dev is untouched)"
    & $psqlPath -h $pgHost -p $pgPort -U $pgUser -d postgres -v ON_ERROR_STOP=1 -c "CREATE DATABASE $disposableDb;" | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "Failed to create disposable database $disposableDb"
    }

    $env:MEDICHANNEL_PG_IT_URL = "jdbc:postgresql://${pgHost}:${pgPort}/${disposableDb}"
    $env:MEDICHANNEL_PG_IT_USERNAME = $pgUser
    $env:MEDICHANNEL_PG_IT_PASSWORD = $pgPassword

    Push-Location $scriptDir
    try {
        & ".\mvnw.cmd" test "-Dtest=PersistentAuthLockoutAndRevocationIT"
        $exitCode = $LASTEXITCODE
    } finally {
        Pop-Location
    }
} finally {
    Write-Output "Cleaning up disposable PostgreSQL database: $disposableDb"
    & $psqlPath -h $pgHost -p $pgPort -U $pgUser -d postgres -c "SELECT pg_terminate_backend(pid) FROM pg_stat_activity WHERE datname = '$disposableDb' AND pid <> pg_backend_pid();" | Out-Null
    & $psqlPath -h $pgHost -p $pgPort -U $pgUser -d postgres -c "DROP DATABASE IF EXISTS $disposableDb;" | Out-Null
    Remove-Item Env:PGPASSWORD -ErrorAction SilentlyContinue
    Remove-Item Env:MEDICHANNEL_PG_IT_URL -ErrorAction SilentlyContinue
}

exit $exitCode
