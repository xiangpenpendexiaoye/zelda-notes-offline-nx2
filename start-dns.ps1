param([string]$Address = "", [string]$NotesHost = "porter.local")
$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
. (Join-Path $here "lan-ip.ps1")
if (-not $Address) { $Address = Get-ZnLanAddress }
Write-Host "strict 90DNS  dns :53/tcp+udp  http :80  address $Address  notes $NotesHost -> $Address"
python "$here\dns\zelda_dns.py" --address $Address --notes-host $NotesHost
