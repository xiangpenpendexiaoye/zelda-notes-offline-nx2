package com.zeldanotes.offline

import android.content.Context
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

data class NetCandidate(val iface: String, val ip: String, val label: String)

object NetInfo {
    fun list(): List<NetCandidate> {
        val out = ArrayList<NetCandidate>()
        try {
            val ifaces = Collections.list(NetworkInterface.getNetworkInterfaces()) ?: emptyList()
            for (ni in ifaces) {
                try {
                    if (!ni.isUp || ni.isLoopback) continue
                    val name = ni.name ?: continue
                    if (name.startsWith("rmnet") || name.startsWith("ccmni") || name.startsWith("p2p") ||
                        name.startsWith("tun") || name.startsWith("dummy") || name.startsWith("v4-") ||
                        name.startsWith("ip6tnl") || name.startsWith("gre")) continue
                    val addrs = Collections.list(ni.inetAddresses) ?: emptyList()
                    for (a in addrs) {
                        if (a is Inet4Address && !a.isLoopbackAddress && a.isSiteLocalAddress) {
                            val ip = a.hostAddress ?: continue
                            if (Regex("^(10|192\\.168|172\\.(1[6-9]|2\\d|3[01]))\\..+").matches(ip)) {
                                out.add(NetCandidate(name, ip, labelFor(name)))
                            }
                        }
                    }
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        return out.distinctBy { it.ip }.sortedWith(compareBy<NetCandidate>({ priority(it.iface) }, { it.iface }, { it.ip }))
    }

    fun choose(context: Context, prefs: Prefs): NetCandidate? {
        val all = list()
        if (all.isEmpty()) return null
        val want = prefs.selectedInterface
        if (want != null) all.firstOrNull { it.iface == want }?.let { return it }
        return all.first()
    }

    fun labelFor(iface: String): String = when {
        iface.startsWith("wlan") -> "Wi-Fi"
        iface.startsWith("ap") || iface.startsWith("swlan") || iface.startsWith("softap") -> I18n.s("Phone hotspot", "手机热点")
        iface.startsWith("rndis") || iface.startsWith("usb") || iface.startsWith("eth") -> I18n.s("USB / Ethernet", "USB / 有线网络")
        else -> iface
    }

    private fun priority(iface: String): Int = when {
        iface.startsWith("wlan") -> 0
        iface.startsWith("ap") || iface.startsWith("swlan") || iface.startsWith("softap") -> 1
        iface.startsWith("eth") -> 2
        iface.startsWith("rndis") || iface.startsWith("usb") -> 3
        else -> 9
    }
}
