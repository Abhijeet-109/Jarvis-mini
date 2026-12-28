# Launches J.A.R.V.I.S Eval Bench (Obsidian & Brass) with LiteRT-LM default runtime.
$root = Split-Path -Parent $MyInvocation.MyCommand.Path
Write-Host "Starting J.A.R.V.I.S Eval Bench at http://127.0.0.1:8090 ..." -ForegroundColor Yellow
Write-Host "LiteRT-LM (lora_adapter_int4.litertlm) loads automatically on :9379. Switch to GGUF anytime in the top bar." -ForegroundColor Gray
Start-Process "http://127.0.0.1:8090"
python (Join-Path $root "serve_ui.py")
