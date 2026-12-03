# Local Development Configuration and Secrets

**Last verified against repository source:** 30 November 2026  
**Scope:** Local developer-owned environment only. This guide does not authorize production access, deployment, or database changes.

## Configuration files and who loads them

| Component | Template | Local file | Loading behavior |
|---|---|---|---|
| Backend | [`backend/.env.example`](../backend/.env.example) | `backend/.env` | Spring Boot does **not** load `.env` automatically. The tracked [`backend/run-local.ps1`](../backend/run-local.ps1) reads it into the launcher process, then reads local key files from `%LOCALAPPDATA%\MediChannel\dev-secrets\`. |
| Frontend | [`frontend/.env.example`](../frontend/.env.example) | `frontend/.env.local` | Next.js loads environment files from the frontend project directory. Keep backend-only secrets out of frontend files and all `NEXT_PUBLIC_*` variables. |

Do not overwrite an existing local file when copying a template. These PowerShell examples copy only when the destination does not exist:

```powershell
Set-Location .\backend
if (-not (Test-Path .env)) { Copy-Item .env.example .env }

Set-Location ..\frontend
if (-not (Test-Path .env.local)) { Copy-Item .env.example .env.local }
```

The backend template is a reference for the launcher's input, not a file Spring Boot reads. The frontend template contains local BFF values; it must not contain database credentials, encryption keys, JWT signing keys, or bootstrap passwords.

## Environment variable register

| Variable | Consumer and purpose | Secret? | Notes |
|---|---|---:|---|
| `DB_URL` | Backend datasource URL | May contain credentials; treat as sensitive | Set only to a database you own for local development. Inspect it privately before using the launcher. |
| `DB_USERNAME` | Backend datasource username | Usually no | Local database account only. |
| `DB_PASSWORD` | Backend datasource password | Yes | Supply locally; never commit or print it. |
| `MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY` | Email AES key | Yes | Standard Base64 representation of exactly 32 random bytes. The legacy `MEDICCHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY` spelling is supported by the current email configuration. |
| `MEDICHANNEL_SECURITY_CLINICAL_ENCRYPTION_KEY` | Clinical text AES key (consultation notes, doctor chat) | Yes | Standard Base64 representation of exactly 32 random bytes. Use a different value from the email key. Generate with `openssl rand -base64 32`. |
| `MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY` | Email lookup HMAC key | Yes | At least 32 UTF-8 bytes. The legacy `MEDICCHANNEL_SECURITY_EMAIL_HMAC_KEY` spelling is supported. The application treats this value as UTF-8 text; it does not Base64-decode it. |
| `MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_ACTIVE_KEY_VERSION` / `MEDICHANNEL_SECURITY_STAFF_ACTIVATION_HMAC_KEY_RING` | Versioned activation-code HMAC | Yes | The local launcher loads versioned Base64 files into these process variables. Every key must decode to exactly 32 bytes; the key ring uses `version=Base64Key` entries separated by semicolons. |
| `MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_ACTIVE_KEY_VERSION` / `MEDICHANNEL_SECURITY_STAFF_DISPLAY_NAME_ENCRYPTION_KEY_RING` | Versioned staff display-name AES-256-GCM key ring | Yes | Independent from email encryption. Every key must decode to exactly 32 bytes. |
| `MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_ACTIVE_KEY_VERSION` / `MEDICHANNEL_SECURITY_RATE_LIMIT_SCOPE_HMAC_KEY_RING` | Versioned rate-limit-scope HMAC | Yes | Independent from both activation-code and email HMAC keys. Every key must decode to exactly 32 bytes. |
| `MEDICHANNEL_SECURITY_JWT_PRIVATE_KEY_PEM` / `MEDICHANNEL_SECURITY_JWT_PUBLIC_KEY_PEM` | Names shown in the backend template and backend README | Yes | The direct environment-variable binding for these underscore-separated names is **not verified by a repository integration test**. See the JWT binding trace below. |
| `MEDICHANNEL_SECURITY_JWT_PRIVATEKEYPEM` / `MEDICHANNEL_SECURITY_JWT_PUBLICKEYPEM` | Names set by `run-local.ps1` after reading the PEM files | Yes | These are the launcher’s actual process-variable names. The Java properties are bound through `@ConfigurationProperties`; the exact environment-name binding is not tested in this repository. Use the supported local launcher and key files; do not assume the two spellings are interchangeable. |
| `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED` | Optional first-ADMIN bootstrap switch | No | Bootstrap is for a controlled, one-time local setup only. It is not an ADMIN account-management feature. |
| `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL` | Optional first-ADMIN bootstrap email | Treat as sensitive | Use a fictional local account. |
| `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD` | Optional first-ADMIN bootstrap password | Yes | Never commit, log, or share it. Disable/remove the local setting after the authorized bootstrap. |
| `MEDICHANNEL_BACKEND_URL` | Next.js server-side BFF target | No, but keep server-side | Local template points to the local backend. Do not expose it through `NEXT_PUBLIC_*`. |
| `MEDICHANNEL_DEMO_HTTP` | Next.js temporary HTTP demo guard | No | Keep `false` for ordinary local development. Production/demo behavior is documented separately in [Deployment overview](./deployment-overview.md). |
| `AUTH_COOKIE_SECURE` | Next.js local cookie transport setting | No | `false` is intended only for local loopback HTTP. Use Secure cookies for HTTPS deployments. |
| `MEDICHANNEL_PUBLIC_ORIGIN` | Next.js canonical browser origin | No | Not required for ordinary local development; production/demo configuration is outside this guide. |

`backend/src/main/resources/application.properties` contains a tracked database-password fallback. Its value is intentionally not reproduced here. Do not rely on that fallback; secure removal and rotation require a separate approved task.

## JWT environment-binding trace and unresolved spelling

The source establishes the following chain:

1. [`JwtProperties.java`](../backend/src/main/java/com/medichannel/backend/config/JwtProperties.java) is annotated with `@ConfigurationProperties(prefix = "medichannel.security.jwt")` and declares `privateKeyPem` and `publicKeyPem`.
2. [`JwtConfiguration.java`](../backend/src/main/java/com/medichannel/backend/config/JwtConfiguration.java) enables that properties class.
3. [`JwtService.java`](../backend/src/main/java/com/medichannel/backend/service/JwtService.java) reads those fields, parses the private value as PKCS#8 RSA PEM and the public value as X.509 RSA PEM, then uses them for RS256 signing and verification.
4. [`run-local.ps1`](../backend/run-local.ps1) reads `jwt-private.pem` and `jwt-public.pem` from the local secrets directory and sets the process variables `MEDICHANNEL_SECURITY_JWT_PRIVATEKEYPEM` and `MEDICHANNEL_SECURITY_JWT_PUBLICKEYPEM`.
5. The backend template and README instead show underscore-separated `...PRIVATE_KEY_PEM` and `...PUBLIC_KEY_PEM`.

The current tests exercise JWT behavior with `JwtProperties` values, but do not test either environment-variable spelling through Spring Boot binding. The source therefore does not establish that the template/README spellings work as direct environment variables or that the launcher's names bind successfully. This guide does not claim that they are aliases. The existing launcher and local key files are the intended path, but successful JWT binding remains unverified; if startup reports missing JWT properties, stop and ask the maintainer rather than guessing another spelling. Do not copy JWT PEM values into frontend configuration.

## Generate local cryptographic keys

The existing procedure is split across four preserved instruction files:

1. [Create the key-generation workspace](./Keys%20Gen/01.%20Create%20the%20key-generation%20workspace.txt)
2. [Create the Java key generator](./Keys%20Gen/02.%20Create%20the%20Java%20key%20generator.txt)
3. [Compile and generate the keys](./Keys%20Gen/03.%20Compile%20and%20generate%20the%20keys.txt)
4. [Verify generated file names and sizes](./Keys%20Gen/04.%20Verify%20your%20generated%20keys.txt)

The instructions create the generator source under `%TEMP%\MediChannelKeyGenerator\` and use Java's `SecureRandom` to write key files under `%LOCALAPPDATA%\MediChannel\dev-secrets\`:

| File | Generated value |
|---|---|
| `email-encryption.key` | 32 random AES bytes encoded as standard Base64 |
| `email-hmac.key` | 32 random bytes represented as Base64 text; the application consumes that text as UTF-8 |
| `jwt-private.pem` | RSA 2048-bit private key in PKCS#8 PEM |
| `jwt-public.pem` | Matching generated RSA public key in X.509 PEM |

The generator checks for any of the four files before writing and refuses normal regeneration if one exists. It reports file names and lengths, not key values. It is a Java source snippet in text instructions, not a maintained PowerShell key-generation script.

### Stage 2B local cryptographic key files

The local backend launcher additionally requires independent v1 keys and active-version files for these services:

| Purpose | Key file | Active-version file |
|---|---|---|
| Staff activation-code HMAC | `staff-activation-hmac-v1.key` | `staff-activation-hmac.active-version` |
| Staff display-name encryption | `staff-display-name-encryption-v1.key` | `staff-display-name-encryption.active-version` |
| Rate-limit-scope HMAC | `rate-limit-scope-hmac-v1.key` | `rate-limit-scope-hmac.active-version` |

Each key file contains only the standard Base64 encoding of 32 random bytes. Each active-version file contains the corresponding version number (initially `1`). To provision these local-only files, use a trusted local PowerShell session to generate each key with `System.Security.Cryptography.RandomNumberGenerator`, encode it with `[Convert]::ToBase64String`, and save it under `%LOCALAPPDATA%\MediChannel\dev-secrets\`. Create each destination only if it does not already exist; do not overwrite existing key material. Write the active-version files as `1`. The key bytes must never be displayed, copied into the repository, or placed in `.env`, `.env.example`, documentation, command-line arguments, or frontend configuration.

For a new local setup, this PowerShell snippet creates the Stage 2B files only when none of the six destinations already exist. It writes no key values to the console:

```powershell
$secretDir = Join-Path $env:LOCALAPPDATA "MediChannel\dev-secrets"
$keyNames = @(
    "staff-activation-hmac-v1.key",
    "staff-display-name-encryption-v1.key",
    "rate-limit-scope-hmac-v1.key"
)
$activeNames = @(
    "staff-activation-hmac.active-version",
    "staff-display-name-encryption.active-version",
    "rate-limit-scope-hmac.active-version"
)
$allNames = $keyNames + $activeNames
$paths = @($allNames | ForEach-Object { Join-Path $secretDir $_ })
foreach ($path in $paths) {
    if (Test-Path $path) { throw "A Stage 2B key file already exists; do not overwrite it." }
}
New-Item -ItemType Directory -Path $secretDir -Force | Out-Null
$rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
try {
    foreach ($name in $keyNames) {
        [byte[]]$bytes = New-Object byte[] 32
        try {
            $rng.GetBytes($bytes)
            [System.IO.File]::WriteAllText(
                (Join-Path $secretDir $name),
                [Convert]::ToBase64String($bytes),
                [System.Text.Encoding]::ASCII
            )
        }
        finally {
            [Array]::Clear($bytes, 0, $bytes.Length)
        }
    }
    foreach ($name in $activeNames) {
        [System.IO.File]::WriteAllText(
            (Join-Path $secretDir $name),
            "1",
            [System.Text.Encoding]::ASCII
        )
    }
}
finally {
    $rng.Dispose()
}
Write-Host "Created local Stage 2B key files; key values were not displayed."
```

`run-local.ps1` loads all matching versioned key files, checks canonical Base64 and the 32-byte decoded length, verifies that each active version exists, then passes the resulting key ring to Spring in process environment variables. It reports only validation status. Retain prior key files in the ring during rotation so ciphertext and persisted HMACs remain verifiable; do not remove an old version until dependent activation records have expired/been consumed, rate-limit buckets have expired, or display-name ciphertext has been re-encrypted and verified. Do not copy production keys to a developer machine.

### Limitations of the existing procedure

- It does not configure or verify current-user-only Windows ACLs; files inherit directory permissions.
- It does not independently validate that the written RSA public/private files match.
- Its check-before-write approach is not an atomic create operation.
- A failure part-way through writing can leave a partial set of key files; the next normal run will refuse to proceed while any expected key file exists. Do not delete or replace files without first understanding whether they are in use.
- The launcher's validation checks AES decoding/length, HMAC UTF-8 length, and PEM marker text. It does not verify the RSA pair or database target.
- The launcher's `-ValidateOnly` mode does not connect to PostgreSQL and does not prove that `DB_URL` is local.

Do not overwrite existing key files or generate a new set for a database that contains data encrypted or indexed with the existing keys. The AES key is needed to decrypt existing encrypted email; the HMAC key is needed to reproduce email lookup hashes; JWT key replacement invalidates tokens signed by the prior private key. Keep a securely protected, encrypted backup of the keys needed to recover a local database, stored separately from this repository. Losing the encryption/HMAC keys can make existing protected values unusable. Never put key files or backups in Git, chat, email, or frontend configuration.

## Safe local startup sequence

1. Create a PostgreSQL 18 local development instance and a disposable database for this project. PostgreSQL 18 is the documented baseline because CI uses it; this is **not** a stated minimum supported version.
2. Copy the backend template only if `backend/.env` does not already exist. Fill local database settings in that file without sharing its contents.
3. Before running any backend command, inspect `DB_URL` privately. It must identify your own local database (for example, loopback host and the intended local database name). If the target is remote, shared, production, or unclear, stop. Never run this local launcher against production.
4. Generate the local key files once, or verify that the expected local files already exist. Keep them stable across restarts.
5. Provision the three separate Stage 2B key rings and active-version files as described above; do not use or derive them from email keys.
6. From `backend/`, run `.\run-local.ps1 -ValidateOnly`. This checks required variables and basic key formats, but does **not** validate the database target, RSA pair, or successful JWT environment binding.
7. Only after independently confirming the database target, run `.\run-local.ps1`. Flyway is enabled at Spring startup and can execute pending migrations against the configured database.
8. Copy the frontend template only if `frontend/.env.local` does not exist, then from `frontend/` run `npm ci` and `npm run dev`.

The backend port is 8080 and the Next.js development server defaults to 3000. No production configuration, remote database, or deployment is part of this procedure.
