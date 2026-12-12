$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")
if (!(Test-Path ".venv/Scripts/python.exe") -or !(Test-Path "frontend/dist/index.html")) {
    throw "Run scripts/setup.ps1 before opening the console."
}
& "$PSScriptRoot/keys.ps1"
$url = "http://127.0.0.1:8765"
$headers = @{"X-Operator-Key" = $env:OMNIDOT_OPERATOR_KEY}
function Test-OmniDotConsole {
    try {
        $state = Invoke-RestMethod "$url/operator/state" -Headers $headers -TimeoutSec 2
        return $null -ne $state.PSObject.Properties["permissions"]
    } catch { return $false }
}
if (!(Test-OmniDotConsole)) {
    if (Get-NetTCPConnection -State Listen -LocalPort 8765 -ErrorAction SilentlyContinue) {
        throw "Another service or a gateway with different operator credentials is listening on port 8765."
    }
    Start-Process -WindowStyle Hidden -FilePath (Resolve-Path ".venv/Scripts/python.exe") -ArgumentList "-m","backend.serve" -WorkingDirectory (Get-Location)
    for ($attempt = 0; $attempt -lt 20; $attempt++) {
        Start-Sleep -Milliseconds 300
        if (Test-OmniDotConsole) { break }
    }
    if (!(Test-OmniDotConsole)) { throw "The local gateway could not start." }
}
Set-Clipboard $env:OMNIDOT_OPERATOR_KEY
Start-Process $url
Write-Host "Paste the copied key into the operator console. This window will clear it from the clipboard after 60 seconds."
Start-Sleep -Seconds 60
if (([string](Get-Clipboard -Raw)).TrimEnd() -ceq $env:OMNIDOT_OPERATOR_KEY) { Set-Clipboard -Value "" }
