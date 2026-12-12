$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..")
if (!(Test-Path .venv/Scripts/python.exe)) { py -3 -m venv .venv }
& .venv/Scripts/python.exe -m ensurepip
& .venv/Scripts/python.exe -m pip install -r backend/requirements.txt
if ($LASTEXITCODE) { exit $LASTEXITCODE }
Push-Location frontend
npm.cmd ci
if ($LASTEXITCODE) { exit $LASTEXITCODE }
npm.cmd run build
Pop-Location
exit $LASTEXITCODE
