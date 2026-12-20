param([string]$Address = "192.168.0.105", [string]$NotesHost = "porter.local")
$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
Write-Host "strict 90DNS  dns :53/tcp+udp  http :80  address $Address  notes $NotesHost -> $Address"
python "$here\dns\zelda_dns.py" --address $Address --notes-host $NotesHost
