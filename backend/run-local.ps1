
param(
    [switch]$ValidateOnly
)

$ErrorActionPreference = "Stop"

Write-Host ""
Write-Host "========== MEDICHANNEL LOCAL BACKEND =========="

$envFile = Join-Path $PSScriptRoot ".env"
$mavenWrapper = Join-Path $PSScriptRoot "mvnw.cmd"
$secretDir = Join-Path $env:LOCALAPPDATA "MediChannel\dev-secrets"

# Check required files.
if (-not (Test-Path $envFile)) {
    throw "backend/.env is missing."
}

if (-not (Test-Path $mavenWrapper)) {
    throw "Maven wrapper mvnw.cmd was not found."
}

if (-not (Test-Path $secretDir)) {
    throw "Local development secrets folder was not found."
}

# Load .env assignments.
# Unrecognised lines are preserved in .env but ignored.
$lineNumber = 0

foreach ($line in Get-Content $envFile) {
    $lineNumber++
    $trimmed = $line.Trim()

    if ([string]::IsNullOrWhiteSpace($trimmed) -or
        $trimmed.StartsWith("#")) {
        continue
    }

    if ($trimmed -notmatch '^([A-Za-z_][A-Za-z0-9_]*)\s*=\s*(.*)$') {
        Write-Host "Ignoring unrecognised .env line $lineNumber."
        continue
    }

    $name = $Matches[1]
    $value = $Matches[2].Trim()

    if ($value.Length -ge 2) {
        if (($value.StartsWith('"') -and $value.EndsWith('"')) -or
            ($value.StartsWith("'") -and $value.EndsWith("'"))) {
            $value = $value.Substring(1, $value.Length - 2)
        }
    }

    [Environment]::SetEnvironmentVariable(
        $name,
        $value,
        [EnvironmentVariableTarget]::Process
    )
}

# Read local development security keys.
$aesFile = Join-Path $secretDir "email-encryption.key"
$hmacFile = Join-Path $secretDir "email-hmac.key"
$privateFile = Join-Path $secretDir "jwt-private.pem"
$publicFile = Join-Path $secretDir "jwt-public.pem"

$keyFiles = @($aesFile, $hmacFile, $privateFile, $publicFile)

foreach ($file in $keyFiles) {
    if (-not (Test-Path $file)) {
        throw "Required local security key file is missing: $([System.IO.Path]::GetFileName($file))"
    }
}

$aesKey = (Get-Content $aesFile -Raw).Trim()
$hmacKey = (Get-Content $hmacFile -Raw).Trim()
$privatePem = (Get-Content $privateFile -Raw).Trim()
$publicPem = (Get-Content $publicFile -Raw).Trim()

# Map files to Spring Boot environment variables.
$env:MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY = $aesKey
$env:MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY = $hmacKey
$env:MEDICHANNEL_SECURITY_JWT_PRIVATEKEYPEM = $privatePem
$env:MEDICHANNEL_SECURITY_JWT_PUBLICKEYPEM = $publicPem

# Validate database configuration.
$requiredVariables = @(
    "DB_URL",
    "DB_USERNAME",
    "DB_PASSWORD"
)

$missing = @()

foreach ($name in $requiredVariables) {
    $value = [Environment]::GetEnvironmentVariable($name)

    if ([string]::IsNullOrWhiteSpace($value)) {
        $missing += $name
    }
}

if ($missing.Count -gt 0) {
    throw "Missing database configuration: $($missing -join ', ')"
}

# Validate AES-256 key.
try {
    $aesBytes = [Convert]::FromBase64String($aesKey)

    if ($aesBytes.Length -ne 32) {
        throw "Incorrect AES key length."
    }
}
catch {
    throw "Email encryption key must be Base64 encoding of exactly 32 bytes."
}

# Validate HMAC key.
if ([System.Text.Encoding]::UTF8.GetByteCount($hmacKey) -lt 32) {
    throw "Email HMAC key must contain at least 32 UTF-8 bytes."
}

# Validate RSA PEM formats.
if ($privatePem -notmatch '-----BEGIN PRIVATE KEY-----') {
    throw "JWT private key must use PKCS#8 PEM format."
}

if ($publicPem -notmatch '-----BEGIN PUBLIC KEY-----') {
    throw "JWT public key must use X.509 PEM format."
}

Write-Host ""
Write-Host "Database configuration: OK"
Write-Host "AES encryption key: OK"
Write-Host "HMAC key: OK"
Write-Host "JWT private key format: OK"
Write-Host "JWT public key format: OK"
Write-Host ""
Write-Host "Configuration validation successful."

if ($ValidateOnly) {
    Write-Host "Validation-only mode. Backend was not started."
    return
}

Write-Host "Starting Spring Boot..."
Write-Host ""

Push-Location $PSScriptRoot

try {
    & $mavenWrapper spring-boot:run

    if ($LASTEXITCODE -ne 0) {
        throw "Spring Boot exited with code $LASTEXITCODE."
    }
}
finally {
    Pop-Location
}
