$ErrorActionPreference = "Stop"
$dir = Join-Path $PSScriptRoot "../.local/fallback"
New-Item -Force -Type Directory $dir | Out-Null
function Receive-Verified($url, $name, $hash) {
    $path = Join-Path $dir $name
    if (!(Test-Path $path) -or (Get-FileHash $path).Hash -ne $hash) {
        curl.exe -fLsS --retry 2 $url -o "$path.part"
        if ($LASTEXITCODE -or (Get-FileHash "$path.part").Hash -ne $hash) { throw "Download verification failed for $name" }
        Move-Item -Force -LiteralPath "$path.part" -Destination $path
    }
}
Receive-Verified "https://github.com/ggml-org/llama.cpp/releases/download/b13171/llama-b13171-bin-win-cpu-x64.zip" "llama.zip" "5d91f747a77f5418ba825ec7f6b7a51c31fdbada720a51ad6ba3c3982525fbef"
Expand-Archive -Force (Join-Path $dir "llama.zip") $dir
Receive-Verified "https://huggingface.co/unsloth/Qwen3-0.6B-GGUF/resolve/50968a4468ef4233ed78cd7c3de230dd1d61a56b/Qwen3-0.6B-Q4_K_M.gguf" "Qwen3-0.6B-Q4_K_M.gguf" "ac2d97712095a558e31573f62f466a3f9d93990898b0ec79d7c974c1780d524a"
