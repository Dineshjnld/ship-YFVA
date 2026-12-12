param([string]$Serial, [switch]$InstallOnly)
$ErrorActionPreference = "Stop"
$dir = Join-Path $PSScriptRoot "../.local/mirror"
$exe = Join-Path $dir "scrcpy-win64-v5.1/scrcpy.exe"
if (!(Test-Path $exe)) {
    New-Item -Force -Type Directory $dir | Out-Null
    $zip = Join-Path $dir "scrcpy.zip"
    curl.exe -fLsS --retry 2 "https://github.com/Genymobile/scrcpy/releases/download/v5.1/scrcpy-win64-v5.1.zip" -o $zip
    if ($LASTEXITCODE -or (Get-FileHash $zip).Hash -ne "c605b06a5875f54dcceecc499dcee0eca0e3102ecfacf738660c12dbcbdc78d4") { throw "Mirror download failed verification" }
    Expand-Archive -Force $zip $dir
}
if (!$InstallOnly) {
    if (!$Serial) { throw "Pass -Serial for the authorized target phone." }
    & $exe --serial $Serial --no-control --no-audio --max-size 1024 --max-fps 20
}
