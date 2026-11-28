# MediChannel Backend

## Local startup

The backend requires PostgreSQL and the following environment variables:

- `DB_URL`
- `DB_USERNAME`
- `DB_PASSWORD`
- `MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY`
- `MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY`
- `MEDICHANNEL_SECURITY_JWT_PRIVATE_KEY_PEM`
- `MEDICHANNEL_SECURITY_JWT_PUBLIC_KEY_PEM`

The legacy `MEDICCHANNEL_*` spelling for the email encryption and HMAC keys remains supported for compatibility. Canonical local configuration should use `MEDICHANNEL_*`.

The tracked [`.env.example`](../.env.example) contains variable names only. Generate local values outside the repository or in the protected process environment. Do not print or commit private keys or secret values.

Windows PowerShell example:

```powershell
$env:DB_URL = "jdbc:postgresql://localhost:5432/medichannel_dev"
$env:DB_USERNAME = "<local database user>"
$env:DB_PASSWORD = "<local database password>"
$env:MEDICHANNEL_SECURITY_EMAIL_ENCRYPTION_KEY = "<base64-encoded 32-byte AES key>"
$env:MEDICHANNEL_SECURITY_EMAIL_HMAC_KEY = "<local HMAC key of at least 32 bytes>"
$env:MEDICHANNEL_SECURITY_JWT_PRIVATE_KEY_PEM = "<PKCS8 RSA private key PEM>"
$env:MEDICHANNEL_SECURITY_JWT_PUBLIC_KEY_PEM = "<X509 RSA public key PEM>"

Set-Location backend
.\mvnw.cmd spring-boot:run
```

The application does not require migration execution for normal source startup when the intended database already contains the reviewed Flyway history. Never run or modify migrations without separate approval.

Optional one-time ADMIN bootstrap variables are:

- `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_ENABLED`
- `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_EMAIL`
- `MEDICHANNEL_SECURITY_ADMIN_BOOTSTRAP_PASSWORD`

Enable the bootstrap only for a reviewed, one-time server startup. Remove and disable the variables immediately afterward. Never place bootstrap credentials in source or logs.
