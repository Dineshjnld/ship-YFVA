Set-Location (Join-Path $PSScriptRoot "..")
& "$PSScriptRoot/keys.ps1"
& .venv/Scripts/python.exe -m backend.serve
