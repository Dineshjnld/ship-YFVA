Set-Location (Join-Path $PSScriptRoot "..")
& .venv/Scripts/python.exe -c "from backend.android_engine import discover_devices; print('Authorized Android devices:', discover_devices())"
Write-Output "Dashboard bundle present: $(Test-Path frontend/dist/index.html)"
Write-Output "Fallback weights present: $(Test-Path .local/fallback/Qwen3-0.6B-Q4_K_M.gguf)"
