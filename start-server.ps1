param([string]$Address = "")
$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
. (Join-Path $here "lan-ip.ps1")
if (-not $Address) { $Address = Get-ZnLanAddress }
Write-Host "Zelda Notes local server  gRPC(h2c) :6677  HTTP :6678  (advertise $Address)"
Write-Host "Firewall: allow python.exe / TCP 6677,6678 on Private networks only."
python "$here\server\zelda_notes_server.py" --host 0.0.0.0 --advertise-host $Address
