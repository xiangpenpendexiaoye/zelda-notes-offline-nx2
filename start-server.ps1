$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
$adv = $args.Count -ge 1 ? $args[0] : "192.168.0.105"
Write-Host "Zelda Notes local server  gRPC(h2c) :6677  HTTP :6678  (advertise $adv)"
Write-Host "Firewall: allow python.exe / TCP 6677,6678 on Private networks only."
python "$here\server\zelda_notes_server.py" --host 0.0.0.0 --advertise-host $adv
