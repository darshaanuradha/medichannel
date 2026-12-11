
param(
    [switch]$ValidateOnly,
    [switch]$NoSeed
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
$activationHmacActiveVersionFile =
    Join-Path $secretDir "staff-activation-hmac.active-version"
$displayNameActiveVersionFile =
    Join-Path $secretDir "staff-display-name-encryption.active-version"
$rateLimitHmacActiveVersionFile =
    Join-Path $secretDir "rate-limit-scope-hmac.active-version"

$keyFiles = @(
    $aesFile,
    $hmacFile,
    $privateFile,
    $publicFile,
    $activationHmacActiveVersionFile,
    $displayNameActiveVersionFile,
    $rateLimitHmacActiveVersionFile
)

foreach ($file in $keyFiles) {
    if (-not (Test-Path $file)) {
        throw "Required local security key file is missing: $([System.IO.Path]::GetFileName($file))"
    }
}

$aesKey = (Get-Content $aesFile -Raw).Trim()
$hmacKey = (Get-Content $hmacFile -Raw).Trim()
$privatePem = (Get-Content $privateFile -Raw).Trim()
$publicPem = (Get-Content $publicFile -Raw).Trim()

function Read-VersionedKeyRing {
    param(
        [string]$KeyName,
        [string]$ActiveVersionFile,
        [string]$Description
    )

    $keyFiles = @(
        Get-ChildItem -LiteralPath $secretDir -File -Filter "$KeyName-v*.key"
    )
    if ($keyFiles.Count -eq 0) {
        throw "No versioned $Description key files were found."
    }

    $versions = @()
    $entries = @()
    foreach ($file in $keyFiles) {
        if ($file.Name -notmatch "^$([System.Text.RegularExpressions.Regex]::Escape($KeyName))-v([1-9][0-9]*)\.key$") {
            throw "Malformed versioned $Description key filename."
        }

        $version = [int]$Matches[1]
        if ($version -gt 32767 -or $versions -contains $version) {
            throw "Invalid or duplicate version in $Description key filenames."
        }

        $encodedKey = (Get-Content -LiteralPath $file.FullName -Raw).Trim()
        try {
            $keyBytes = [Convert]::FromBase64String($encodedKey)
            if ($keyBytes.Length -ne 32 -or
                [Convert]::ToBase64String($keyBytes) -cne $encodedKey) {
                throw "Incorrect key format."
            }
        }
        catch {
            throw "$Description keys must be canonical Base64 encoding of exactly 32 bytes."
        }
        finally {
            if ($null -ne $keyBytes) {
                [Array]::Clear($keyBytes, 0, $keyBytes.Length)
            }
        }

        $versions += $version
        $entries += "$version=$encodedKey"
    }

    $activeVersion = (Get-Content -LiteralPath $ActiveVersionFile -Raw).Trim()
    if ($activeVersion -notmatch '^[1-9][0-9]*$' -or
        [int]$activeVersion -gt 32767 -or
        $versions -notcontains [int]$activeVersion) {
        throw "The active $Description key version must name a configured key file."
    }

    return @{
        ActiveVersion = $activeVersion
        KeyRing = $entries -join ";"
    }
}

$activationKeyRing = Read-VersionedKeyRing `
    -KeyName "staff-activation-hmac" `
    -ActiveVersionFile $activationHmacActiveVersionFile `
    -Description "staff activation HMAC"
$displayNameKeyRing = Read-VersionedKeyRing `
    -KeyName "staff-display-name-encryption" `
    -ActiveVersionFile $displayNameActiveVersionFile `
    -Description "staff display-name encryption"
$rateLimitKeyRing = Read-VersionedKeyRing `
    -KeyName "rate-limit-scope-hmac" `
    -ActiveVersionFile $rateLimitHmacActiveVersionFile `
    -Description "rate-limit scope HMAC"

# Map files to Spring Boot environment variables.
$env:MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY = $aesKey
$clinicalKeyFile = Join-Path $secretDir "clinical-encryption.key"
if (Test-Path $clinicalKeyFile) {
    $env:MEDICHANNEL_SECURITY_CLINICAL_ENCRYPTION_KEY = (Get-Content -Raw $clinicalKeyFile).Trim()
} elseif ([string]::IsNullOrWhiteSpace($env:MEDICHANNEL_SECURITY_CLINICAL_ENCRYPTION_KEY)) {
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    $bytes = New-Object byte[] 32
    $rng.GetBytes($bytes)
    $generatedClinicalKey = [Convert]::ToBase64String($bytes)
    [Array]::Clear($bytes, 0, $bytes.Length)
    Set-Content -LiteralPath $clinicalKeyFile -Value $generatedClinicalKey -NoNewline
    $env:MEDICHANNEL_SECURITY_CLINICAL_ENCRYPTION_KEY = $generatedClinicalKey
    Write-Host "Generated local clinical encryption key at $clinicalKeyFile."
}
$env:MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY = $hmacKey
$env:MEDICHANNEL_SECURITY_JWT_PRIVATEKEYPEM = $privatePem
$env:MEDICHANNEL_SECURITY_JWT_PUBLICKEYPEM = $publicPem
$env:MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_ACTIVE_KEY_VERSION =
    $activationKeyRing.ActiveVersion
$env:MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_KEY_RING =
    $activationKeyRing.KeyRing
$env:MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_ACTIVE_KEY_VERSION =
    $displayNameKeyRing.ActiveVersion
$env:MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_KEY_RING =
    $displayNameKeyRing.KeyRing
$env:MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_ACTIVE_KEY_VERSION =
    $rateLimitKeyRing.ActiveVersion
$env:MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_KEY_RING =
    $rateLimitKeyRing.KeyRing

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

# Default to the local dev profile unless explicitly overridden.
if ([string]::IsNullOrWhiteSpace($env:SPRING_PROFILES_ACTIVE)) {
    $env:SPRING_PROFILES_ACTIVE = "dev"
}

if ($NoSeed) {
    $env:MEDICHANNEL_SEED_DEV_ENABLED = "false"
} elseif ([string]::IsNullOrWhiteSpace($env:MEDICHANNEL_SEED_DEV_ENABLED)) {
    $env:MEDICHANNEL_SEED_DEV_ENABLED = "true"
}

Write-Host ""
Write-Host "Database configuration: OK"
Write-Host "AES encryption key: OK"
Write-Host "HMAC key: OK"
Write-Host "Staff activation HMAC key ring: OK"
Write-Host "Staff display-name encryption key ring: OK"
Write-Host "Rate-limit scope HMAC key ring: OK"
Write-Host "JWT private key format: OK"
Write-Host "JWT public key format: OK"
Write-Host "Spring profile: $env:SPRING_PROFILES_ACTIVE"
Write-Host "Dev sample data seeder: $(if ($env:MEDICHANNEL_SEED_DEV_ENABLED -eq 'false') { 'disabled' } else { 'enabled (runs on startup)' })"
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
