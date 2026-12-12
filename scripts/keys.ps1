param([ValidateSet("operator","webhook")][string]$Copy)
$ErrorActionPreference = "Stop"
$vault = Join-Path $env:LOCALAPPDATA "OmniDot"
New-Item -Force -Type Directory $vault | Out-Null
foreach ($kind in "operator","webhook") {
    $path = Join-Path $vault "$kind.dpapi"
    if (!(Test-Path $path)) {
        $bytes = New-Object byte[] 32
        $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
        try { $rng.GetBytes($bytes) } finally { $rng.Dispose() }
        ConvertTo-SecureString ([Convert]::ToBase64String($bytes)) -AsPlainText -Force | ConvertFrom-SecureString | Set-Content $path
    }
    $secret = Get-Content -Raw $path | ForEach-Object { ConvertTo-SecureString $_.Trim() }
    $plain = [Net.NetworkCredential]::new("", $secret).Password
    $name = "OMNIDOT_$($kind.ToUpper())_KEY"
    if (![Environment]::GetEnvironmentVariable($name)) { [Environment]::SetEnvironmentVariable($name, $plain) }
    if ($Copy -eq $kind) { Set-Clipboard ([Environment]::GetEnvironmentVariable($name)) }
}
