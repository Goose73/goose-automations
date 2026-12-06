# Run locally on the owner's PC. Requires Java keytool and authenticated GitHub CLI.
$ErrorActionPreference = 'Stop'
$repo = 'Goose73/goose-automations'
if (-not (Get-Command keytool -ErrorAction SilentlyContinue)) { throw 'Install a JDK and add keytool to PATH.' }
if (-not (Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Install GitHub CLI and sign in using gh auth login.' }
gh auth status
if ($LASTEXITCODE -ne 0) { throw 'Sign in to GitHub CLI first.' }
$existing = gh secret list --repo $repo --json name | ConvertFrom-Json
if ($LASTEXITCODE -ne 0) { throw 'Cannot access repository secrets.' }
if ($existing.name -contains 'GOOSE_KEYSTORE_BASE64' -or $existing.name -contains 'GOOSE_KEYSTORE_PASSWORD') { throw 'Signing secrets already exist. Do not rotate them; use the original key.' }
$keyPath = Read-Host 'Enter an absolute path for your private signing key (.p12), outside the repository'
if (-not [IO.Path]::IsPathRooted($keyPath) -or (Test-Path -LiteralPath $keyPath)) { throw 'Choose a new, absolute file path; never overwrite an existing signing key.' }
keytool -genkeypair -keystore $keyPath -storetype PKCS12 -alias goose -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Goose Automations'
if ($LASTEXITCODE -ne 0) { throw 'Key generation failed.' }
[Convert]::ToBase64String([IO.File]::ReadAllBytes($keyPath)) | gh secret set GOOSE_KEYSTORE_BASE64 --repo $repo
if ($LASTEXITCODE -ne 0) { throw 'Uploading key failed; keep the original key file.' }
Write-Host 'Enter exactly the same keystore password at the next prompt.'
gh secret set GOOSE_KEYSTORE_PASSWORD --repo $repo
if ($LASTEXITCODE -ne 0) { throw 'Password upload failed. Retain the original key and complete the missing secret manually.' }
Write-Host 'Signing configured. Keep a secure backup of the .p12 and password. Run Signed Android release on main in GitHub Actions.'
