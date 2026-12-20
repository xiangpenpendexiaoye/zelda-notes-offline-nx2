param([string]$Address = "", [string]$NotesHost = "porter.local")
$ErrorActionPreference = "Stop"
$here = Split-Path -Parent $MyInvocation.MyCommand.Path
. (Join-Path $here "lan-ip.ps1")
if (-not $Address) { $Address = Get-ZnLanAddress }
$py = (Get-Command python).Source
New-Item -ItemType Directory -Force "$here\server\logs","$here\dns\logs" | Out-Null

# start (or restart) the notes server: gRPC h2c :6677 + HTTP :6678 (phone page at /)
Get-NetTCPConnection -State Listen -LocalPort 6677,6678 -ErrorAction SilentlyContinue |
  Select-Object -ExpandProperty OwningProcess -Unique | ForEach-Object { Stop-Process -Id $_ -Force -ErrorAction SilentlyContinue }
$s = Start-Process -FilePath $py -ArgumentList "`"$here\server\zelda_notes_server.py`" --host 0.0.0.0 --advertise-host $Address" `
     -RedirectStandardOutput "$here\server\logs\server.out.log" -RedirectStandardError "$here\server\logs\server.err.log" -WindowStyle Hidden -PassThru

# start (or restart) the strict 90DNS server: UDP/TCP 53 + connectivity HTTP 80
Get-NetUDPEndpoint -LocalPort 53 -ErrorAction SilentlyContinue |
  Select-Object -ExpandProperty OwningProcess -Unique | ForEach-Object { Stop-Process -Id $_ -Force -ErrorAction SilentlyContinue }
Get-NetTCPConnection -State Listen -LocalPort 53,80 -ErrorAction SilentlyContinue |
  Select-Object -ExpandProperty OwningProcess -Unique | ForEach-Object { if ($_ -ne 4) { Stop-Process -Id $_ -Force -ErrorAction SilentlyContinue } }
$d = Start-Process -FilePath $py -ArgumentList "`"$here\dns\zelda_dns.py`" --address $Address --notes-host $NotesHost" `
     -RedirectStandardOutput "$here\dns\logs\dns.out.log" -RedirectStandardError "$here\dns\logs\dns.err.log" -WindowStyle Hidden -PassThru

Start-Sleep -Seconds 2
Write-Host "notes server started (launcher pid $($s.Id)): logs $here\server\logs\server.out.log"
Write-Host "strict 90dns started (launcher pid $($d.Id)): logs $here\dns\logs\dns.out.log"
Write-Host "phone page: http://$Address`:6678/    state: http://$Address`:6678/api/full"
