$ErrorActionPreference = 'Stop'

$requiredCommands = @('initdb', 'pg_ctl', 'psql', 'postgres')
$pgPaths = @{}
foreach ($commandName in $requiredCommands) {
    $command = Get-Command $commandName -ErrorAction SilentlyContinue
    if (-not $command) {
        throw "Required PostgreSQL command is unavailable: $commandName"
    }
    $pgPaths[$commandName] = $command.Source
}

$postgresVersion = & $pgPaths['postgres'] --version 2>$null
if ($LASTEXITCODE -ne 0 -or $postgresVersion -notmatch 'PostgreSQL\) 18\.') {
    throw 'The Stage 2D PostgreSQL tests require the installed PostgreSQL 18 server binaries.'
}

$temporaryBase = [System.IO.Path]::GetFullPath($env:TEMP)
$temporaryRoot = [System.IO.Path]::GetFullPath(
    (Join-Path $temporaryBase (
        'medichannel-stage2d-postgres-' + [Guid]::NewGuid().ToString('N')
    ))
)
$temporaryPrefix = $temporaryBase.TrimEnd(
    [System.IO.Path]::DirectorySeparatorChar,
    [System.IO.Path]::AltDirectorySeparatorChar
) + [System.IO.Path]::DirectorySeparatorChar
if (-not $temporaryRoot.StartsWith(
        $temporaryPrefix,
        [System.StringComparison]::OrdinalIgnoreCase
    )) {
    throw 'The disposable PostgreSQL cluster must be created under the temporary directory.'
}
if (Test-Path -LiteralPath $temporaryRoot) {
    throw 'The unique disposable PostgreSQL directory already exists.'
}

$dataDirectory = Join-Path $temporaryRoot 'data'
$serverLog = Join-Path $temporaryRoot 'postgres.log'
$databaseName = 'medichannel_stage2d_' + [Guid]::NewGuid().ToString('N').Substring(0, 12)
$serverStarted = $false
$serverStopped = $false
$clusterIdentityVerified = $false
$cleanupComplete = $false
$listener = [System.Net.Sockets.TcpListener]::new(
    [System.Net.IPAddress]::Loopback,
    0
)
$listener.Start()
$port = $listener.LocalEndpoint.Port
$listener.Stop()

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$backendRoot = Join-Path $repoRoot 'backend'
$compatibilityScript = Join-Path $repoRoot `
    'backend\src\test\resources\db\v6-test\compatibility_tests.sql'
$mavenWrapper = Join-Path $backendRoot 'mvnw.cmd'
$testEnvironmentNames = @(
    'MEDICHANNEL_TEST_POSTGRES_URL',
    'MEDICHANNEL_TEST_POSTGRES_USERNAME',
    'MEDICHANNEL_TEST_POSTGRES_DATABASE',
    'MEDICHANNEL_TEST_POSTGRES_PORT',
    'MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY',
    'MEDICHANNEL_TEST_POSTGRES_CLUSTER_ROOT'
)
$originalTestEnvironment = @{}
foreach ($name in $testEnvironmentNames) {
    $originalTestEnvironment[$name] =
        [System.Environment]::GetEnvironmentVariable($name, 'Process')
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

function Get-DisposableIdentity {
    param(
        [Parameter(Mandatory = $true)]
        [string] $Database
    )

    $identityQuery = "SELECT current_database() || '|' || " +
        "COALESCE(host(inet_server_addr()), '') || '|' || " +
        "current_setting('port') || '|' || " +
        "current_setting('data_directory') || '|' || " +
        "current_setting('server_version_num');"
    $arguments = @(
        '-X',
        '-h', '127.0.0.1',
        '-p', [string] $port,
        '-U', 'postgres',
        '-w',
        '-d', $Database,
        '-A',
        '-t',
        '-c',
        $identityQuery
    )
    $output = & $pgPaths['psql'] @arguments
    if ($LASTEXITCODE -ne 0) {
        throw 'Unable to verify the disposable PostgreSQL instance identity.'
    }
    return ([string] $output).Trim()
}

function Assert-DisposableIdentity {
    param(
        [Parameter(Mandatory = $true)]
        [string] $Identity,
        [Parameter(Mandatory = $true)]
        [string] $ExpectedDatabase
    )

    $parts = $Identity -split '\|'
    if ($parts.Count -ne 5) {
        throw 'The PostgreSQL identity query returned an invalid result.'
    }
    $actualDataDirectory = [System.IO.Path]::GetFullPath($parts[3])
    $expectedDataDirectory = [System.IO.Path]::GetFullPath($dataDirectory)
    if ($parts[0] -ne $ExpectedDatabase -or
            $parts[1] -ne '127.0.0.1' -or
            $parts[2] -ne [string] $port -or
            $parts[4] -notmatch '^18' -or
            -not $actualDataDirectory.Equals(
                $expectedDataDirectory,
                [System.StringComparison]::OrdinalIgnoreCase
            )) {
        throw 'PostgreSQL identity verification failed; no migration or test may proceed.'
    }
}

function Invoke-DisposablePsql {
    param(
        [Parameter(Mandatory = $true)]
        [string] $Database,
        [Parameter(Mandatory = $true)]
        [string[]] $Arguments
    )

    $commonArguments = @(
        '-X',
        '-h', '127.0.0.1',
        '-p', [string] $port,
        '-U', 'postgres',
        '-w',
        '-d', $Database
    )
    Invoke-PostgresCommand `
        -Executable $pgPaths['psql'] `
        -Arguments ($commonArguments + $Arguments)
}

function Invoke-MavenTest {
    param(
        [Parameter(Mandatory = $true)]
        [string[]] $Arguments
    )

    & $mavenWrapper @Arguments
    if ($LASTEXITCODE -ne 0) {
        throw "Maven test command failed with exit code $LASTEXITCODE."
    }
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

    $clusterIdentity = Get-DisposableIdentity -Database 'postgres'
    Assert-DisposableIdentity `
        -Identity $clusterIdentity `
        -ExpectedDatabase 'postgres'
    $clusterIdentityVerified = $true

    Invoke-DisposablePsql `
        -Database 'postgres' `
        -Arguments @(
            '-v', 'ON_ERROR_STOP=1',
            '-c', "CREATE DATABASE $databaseName;"
        )

    $testDatabaseIdentity = Get-DisposableIdentity -Database $databaseName
    Assert-DisposableIdentity `
        -Identity $testDatabaseIdentity `
        -ExpectedDatabase $databaseName
    $publicTableOutput = Invoke-DisposablePsql `
        -Database $databaseName `
        -Arguments @(
            '-A',
            '-t',
            '-c',
            "SELECT COUNT(*) FROM pg_tables WHERE schemaname = 'public';"
        ) | Out-String
    $publicTableCount = [int] $publicTableOutput.Trim()
    if ($publicTableCount -ne 0) {
        throw 'The newly created test database is not empty; refusing to run migrations.'
    }

    Write-Output (
        "Verified BEFORE migrations: host=127.0.0.1 port=$port " +
        "database=$databaseName data_directory=$dataDirectory " +
        'PostgreSQL=18 public_tables=0 isolated_initdb=true'
    )

    $env:MEDICHANNEL_TEST_POSTGRES_URL =
        "jdbc:postgresql://127.0.0.1:$port/$databaseName"
    $env:MEDICHANNEL_TEST_POSTGRES_USERNAME = 'postgres'
    $env:MEDICHANNEL_TEST_POSTGRES_DATABASE = $databaseName
    $env:MEDICHANNEL_TEST_POSTGRES_PORT = [string] $port
    $env:MEDICHANNEL_TEST_POSTGRES_DATA_DIRECTORY = $dataDirectory
    $env:MEDICHANNEL_TEST_POSTGRES_CLUSTER_ROOT = $temporaryRoot

    Push-Location $backendRoot
    try {
        Invoke-MavenTest -Arguments @(
            'clean',
            '-Dtest=StaffActivationPostgresMigrationTest',
            'test'
        )

        Invoke-DisposablePsql `
            -Database $databaseName `
            -Arguments @(
                '-v', 'ON_ERROR_STOP=1',
                '-f', $compatibilityScript
            )

        Invoke-MavenTest -Arguments @(
            '-Dtest=StaffActivationPostgresIntegrationTest',
            'test'
        )

        Invoke-MavenTest -Arguments @(
            '-Dtest=StaffActivationServiceTest,StaffActivationControllerTest,AuthenticationServiceTest,SecurityConfigAuthorizationTest,AdminStaffAccountServiceTest,AdminStaffAccountControllerTest,ActivationCodeHmacServiceTest,StaffDisplayNameEncryptionServiceTest,StaffCryptographyPropertiesTest,EmailEncryptionServiceTest,EmailHmacServiceTest,UserCreationServiceTest,JwtServiceTest,JwtAuthenticationFilterTest',
            'test'
        )
    }
    finally {
        Pop-Location
    }

    $connectionQuery = 'SELECT COUNT(*) FROM pg_stat_activity ' +
        'WHERE datname = current_database() AND pid <> pg_backend_pid();'
    $connectionOutput = Invoke-DisposablePsql `
        -Database $databaseName `
        -Arguments @(
            '-A',
            '-t',
            '-c',
            $connectionQuery
        ) | Out-String
    $remainingConnections = [int] $connectionOutput.Trim()
    if ($remainingConnections -ne 0) {
        throw "Disposable database still has $remainingConnections active connection(s)."
    }
    Write-Output 'Verified no test connections remain before stopping PostgreSQL.'
}
finally {
    foreach ($name in $testEnvironmentNames) {
        [System.Environment]::SetEnvironmentVariable(
            $name,
            $originalTestEnvironment[$name],
            'Process'
        )
    }

    if ($serverStarted) {
        $remainingConnections = $null
        if ($clusterIdentityVerified) {
            try {
                $connectionQuery = "SELECT COUNT(*) FROM pg_stat_activity " +
                    "WHERE datname = '$databaseName' AND pid <> pg_backend_pid();"
                $connectionOutput = Invoke-DisposablePsql `
                    -Database 'postgres' `
                    -Arguments @(
                        '-A',
                        '-t',
                        '-c',
                        $connectionQuery
                    ) | Out-String
                $remainingConnections = [int] $connectionOutput.Trim()
            }
            catch {
                Write-Warning 'Could not verify test-connection cleanup; the temporary cluster will be retained.'
            }
        }
        else {
            Write-Warning 'The cluster identity was not confirmed; the temporary directory will be retained.'
        }

        if ($null -ne $remainingConnections -and $remainingConnections -eq 0) {
            & $pgPaths['pg_ctl'] `
                -D $dataDirectory `
                -m fast `
                -w `
                stop
            if ($LASTEXITCODE -eq 0) {
                $serverStopped = $true
                $serverStarted = $false
            }
            else {
                Write-Warning 'The disposable PostgreSQL instance did not stop; its data directory was retained.'
            }
        }
        elseif ($null -ne $remainingConnections) {
            Write-Warning 'The disposable database still has active connections; its data directory was retained.'
        }
    }

    if (-not $serverStarted -and (Test-Path -LiteralPath $temporaryRoot)) {
        $resolvedTemporaryRoot = [System.IO.Path]::GetFullPath($temporaryRoot)
        if ($resolvedTemporaryRoot.StartsWith(
                $temporaryPrefix,
                [System.StringComparison]::OrdinalIgnoreCase
            )) {
            Remove-Item -LiteralPath $resolvedTemporaryRoot -Recurse -Force
            $cleanupComplete = $true
        }
    }

    if ($cleanupComplete) {
        if ($serverStopped) {
            Write-Output 'Disposable PostgreSQL instance stopped and temporary files removed.'
        }
        else {
            Write-Output 'Temporary PostgreSQL files removed; the instance never started.'
        }
    }
}
