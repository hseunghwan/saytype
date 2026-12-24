# Create the venv if it is missing, install the pinned requirements, and start the gateway.
# Usage, from any folder: powershell -ExecutionPolicy Bypass -File server\run.ps1
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot

$python = Join-Path $PSScriptRoot '.venv\Scripts\python.exe'
if (-not (Test-Path $python)) {
  Write-Host 'Creating .venv with Python 3.11'
  python -m venv .venv
  if ($LASTEXITCODE -ne 0) { throw 'python -m venv failed' }
}

& $python -m pip install --disable-pip-version-check -q -r requirements.txt
if ($LASTEXITCODE -ne 0) { throw 'pip install failed' }

$env:HF_HUB_DISABLE_SYMLINKS_WARNING = '1'
& $python -m gateway
exit $LASTEXITCODE
