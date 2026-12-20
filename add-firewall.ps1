# Run elevated (administrator): allow the local Zelda Notes services on Private networks.
$ErrorActionPreference = "SilentlyContinue"
New-NetFirewallRule -DisplayName 'ZeldaNotesLocal TCP 53,80,6677,6678' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 53,80,6677,6678 -Profile Private | Out-Null
New-NetFirewallRule -DisplayName 'ZeldaNotesLocal UDP 53' -Direction Inbound -Action Allow -Protocol UDP -LocalPort 53 -Profile Private | Out-Null
Write-Host "ZeldaNotesLocal firewall rules added."
Start-Sleep -Seconds 2
