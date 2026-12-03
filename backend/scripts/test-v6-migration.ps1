$ErrorActionPreference = 'Stop'

$databaseName = 'medichannel_stage1_test'
$pgCommands = @('initdb', 'pg_ctl', 'createdb', 'psql', 'postgres')
$pgPaths = @{}

foreach ($commandName in $pgCommands) {
    $command = Get-Command $commandName -ErrorAction SilentlyContinue
    if (-not $command) {
        throw "Required PostgreSQL command is unavailable: $commandName"
    }
    $pgPaths[$commandName] = $command.Source
}

$postgresVersion = (& $pgPaths['postgres'] --version 2>$null)
if ($LASTEXITCODE -ne 0 -or $postgresVersion -notmatch 'PostgreSQL\) 18\.') {
    throw 'The isolated migration test requires the PostgreSQL 18 server binaries used by CI.'
}

$temporaryRoot = Join-Path $env:TEMP (
    'medichannel-stage1-postgres-' + [Guid]::NewGuid().ToString('N')
)
$temporaryRoot = [System.IO.Path]::GetFullPath($temporaryRoot)
$temporaryBase = [System.IO.Path]::GetFullPath($env:TEMP)
if (-not $temporaryRoot.StartsWith(
        $temporaryBase + [System.IO.Path]::DirectorySeparatorChar,
        [System.StringComparison]::OrdinalIgnoreCase
    )) {
    throw 'The disposable cluster path is not inside the temporary directory.'
}
if (Test-Path -LiteralPath $temporaryRoot) {
    throw 'The unique disposable cluster path already exists.'
}

$dataDirectory = Join-Path $temporaryRoot 'data'
$serverLog = Join-Path $temporaryRoot 'postgres.log'
$serverStarted = $false
$serverStopped = $false
$listener = [System.Net.Sockets.TcpListener]::new(
    [System.Net.IPAddress]::Loopback,
    0
)
$listener.Start()
$port = $listener.LocalEndpoint.Port
$listener.Stop()

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$migrationDirectory = Join-Path $repoRoot 'backend\src\main\resources\db\migration'
$fixtureDirectory = Join-Path $repoRoot 'backend\src\test\resources\db\v6-test'
$seedFile = Join-Path $fixtureDirectory 'seed_legacy_users.sql'
$assertionsFile = Join-Path $fixtureDirectory 'compatibility_tests.sql'
$migrationFiles = @(
    Get-ChildItem -LiteralPath $migrationDirectory -Filter 'V*.sql' |
        Where-Object { $_.Name -match '^V[1-5]__.*\.sql$' } |
        Sort-Object Name
)
if ($migrationFiles.Count -ne 5) {
    throw 'Expected exactly the existing V1-V5 migrations before running V6 tests.'
}

function Invoke-PostgresCommand {
    param(
        [Parameter(Mandatory = $true)]
        [string] $Executable,
        [Parameter(Mandatory = $true)]
        [string[]] $Arguments
    )

    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "PostgreSQL test command failed with exit code $LASTEXITCODE."
    }
}

function Invoke-DisposablePsql {
    param(
        [Parameter(Mandatory = $true)]
        [string[]] $Arguments
    )

    $commonArguments = @(
        '-X',
        '-h', '127.0.0.1',
        '-p', [string] $port,
        '-U', 'postgres',
        '-w',
        '-d', $databaseName
    )
    Invoke-PostgresCommand `
        -Executable $pgPaths['psql'] `
        -Arguments ($commonArguments + $Arguments)
}

try {
    New-Item -ItemType Directory -Path $temporaryRoot | Out-Null

    Invoke-PostgresCommand `
        -Executable $pgPaths['initdb'] `
        -Arguments @(
            '-D', $dataDirectory,
            '-U', 'postgres',
            '--auth=trust',
            '--encoding=UTF8',
            '--no-locale'
        )

    Invoke-PostgresCommand `
        -Executable $pgPaths['pg_ctl'] `
        -Arguments @(
            '-D', $dataDirectory,
            '-l', $serverLog,
            '-o', "-h 127.0.0.1 -p $port -c listen_addresses=127.0.0.1",
            '-w',
            'start'
        )
    $serverStarted = $true

    Invoke-PostgresCommand `
        -Executable $pgPaths['createdb'] `
        -Arguments @(
            '-h', '127.0.0.1',
            '-p', [string] $port,
            '-U', 'postgres',
            '-w',
            $databaseName
        )

    $identity = & $pgPaths['psql'] `
        -X `
        -h '127.0.0.1' `
        -p ([string] $port) `
        -U 'postgres' `
        -w `
        -d $databaseName `
        -At `
        -c "SELECT current_database() || '|' || host(inet_server_addr()) || '|' || current_setting('port') || '|' || current_setting('server_version_num');"
    if ($LASTEXITCODE -ne 0) {
        throw 'Unable to verify the disposable PostgreSQL database identity.'
    }

    $identityParts = $identity -split '\|'
    $identityMismatch = (
        $identityParts.Count -ne 4 -or
        $identityParts[0] -ne $databaseName -or
        $identityParts[1] -ne '127.0.0.1' -or
        $identityParts[2] -ne [string] $port -or
        $identityParts[3] -notmatch '^180'
    )
    if ($identityMismatch) {
        throw (
            'PostgreSQL target verification failed: database={0}, address={1}, port={2}, version={3}.' -f
            $identityParts[0],
            $identityParts[1],
            $identityParts[2],
            $identityParts[3]
        )
    }

    Write-Output "Verified disposable database: $databaseName (127.0.0.1:$port, PostgreSQL 18)"

    foreach ($migrationFile in $migrationFiles) {
        Invoke-DisposablePsql -Arguments @('-v', 'ON_ERROR_STOP=1', '-f', $migrationFile.FullName)
    }

    Invoke-DisposablePsql -Arguments @('-v', 'ON_ERROR_STOP=1', '-f', $seedFile)

    $v6Migration = Join-Path $migrationDirectory 'V6__staff_provisioning_expand.sql'
    if (-not (Test-Path -LiteralPath $v6Migration)) {
        throw 'The V6 migration file is missing.'
    }
    Invoke-DisposablePsql -Arguments @('-v', 'ON_ERROR_STOP=1', '-f', $v6Migration)
    Invoke-DisposablePsql -Arguments @('-v', 'ON_ERROR_STOP=1', '-f', $assertionsFile)

    Write-Output 'V6 migration and compatibility assertions passed.'
}
finally {
    if ($serverStarted) {
        & $pgPaths['pg_ctl'] `
            -D $dataDirectory `
            -m fast `
            -w `
            stop
        if ($LASTEXITCODE -eq 0) {
            $serverStopped = $true
        }
        else {
            Write-Warning 'The disposable PostgreSQL server did not stop cleanly; its temporary directory was retained.'
        }
    }

    if (-not $serverStarted -or $serverStopped) {
        if (Test-Path -LiteralPath $temporaryRoot) {
            Remove-Item -LiteralPath $temporaryRoot -Recurse -Force
        }
        Write-Output 'Disposable PostgreSQL cluster cleanup completed.'
    }
}
