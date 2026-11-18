param([string]$OutputDir = "local-secrets/jwt")
$ErrorActionPreference = 'Stop'
New-Item -ItemType Directory -Force -Path $OutputDir | Out-Null
$priv=Join-Path $OutputDir 'private_key.pem'
$pub=Join-Path $OutputDir 'public_key.pem'
if ((Test-Path $priv) -or (Test-Path $pub)) { throw 'Refusing to overwrite existing JWT keys' }
& openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:3072 -out $priv
if ($LASTEXITCODE -ne 0) { throw 'openssl genpkey failed' }
& openssl rsa -in $priv -pubout -out $pub
if ($LASTEXITCODE -ne 0) { throw 'openssl rsa failed' }
Write-Host "Generated local RSA keys at $OutputDir. Never commit them."
