function Get-ZnLanAddress {
    # Pick this PC's active LAN IPv4 automatically (no hard-coded IP).
    # Prefer an "Up" physical Ethernet adapter (802.3) over Wi-Fi; skip virtual adapters.
    try {
        $adapters = Get-NetAdapter -ErrorAction Stop |
            Where-Object {
                $_.Status -eq 'Up' -and
                $_.InterfaceDescription -notmatch 'VMware|Virtual|Hyper-V|vEthernet|Loopback|Tailscale|ZeroTier|Bluetooth'
            } |
            Sort-Object `
                @{ Expression = { if ($_.MediaType -eq '802.3') { 0 } elseif ($_.MediaType -match '802\.11') { 1 } else { 2 } } }, `
                @{ Expression = { if ($_.Name -match 'Wi-?Fi|WLAN') { 1 } else { 0 } } }
        foreach ($ad in $adapters) {
            $ip = Get-NetIPAddress -InterfaceIndex $ad.ifIndex -AddressFamily IPv4 -ErrorAction SilentlyContinue |
                Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' } |
                Select-Object -First 1 -ExpandProperty IPAddress
            if ($ip) { return $ip }
        }
    } catch { }

    try {
        $ip = Get-NetIPConfiguration -ErrorAction Stop |
            Where-Object { $_.IPv4DefaultGateway -and $_.IPv4Address } |
            ForEach-Object { $_.IPv4Address.IPAddress } |
            Select-Object -First 1
        if ($ip) { return $ip }
    } catch { }

    return '127.0.0.1'
}
