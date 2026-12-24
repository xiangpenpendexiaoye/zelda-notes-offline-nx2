package com.zeldanotes.harness

import com.zeldanotes.core.DnsEndpoint
import com.zeldanotes.core.FileAssetSource
import com.zeldanotes.core.GrpcEndpoint
import com.zeldanotes.core.HttpEndpoint
import com.zeldanotes.core.JdbcStore
import com.zeldanotes.core.ZeldaCore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date

fun main(args: Array<String>) {
    var dataDir = File("dev-data")
    var wwwDir = File("app/src/main/assets/www")
    var dnsDir = File("app/src/main/assets/dns")
    var address = "127.0.0.1"
    var grpcPort = 17677
    var httpPort = 17678
    var dnsPort = 15553
    var connPort = 15580
    var fresh = false
    var i = 0
    while (i < args.size) {
        when (args[i]) {
            "--data-dir" -> dataDir = File(args[++i])
            "--www" -> wwwDir = File(args[++i])
            "--dns-assets" -> dnsDir = File(args[++i])
            "--address" -> address = args[++i]
            "--grpc-port" -> grpcPort = args[++i].toInt()
            "--http-port" -> httpPort = args[++i].toInt()
            "--dns-port" -> dnsPort = args[++i].toInt()
            "--conn-port" -> connPort = args[++i].toInt()
            "--fresh" -> fresh = true
        }
        i++
    }
    if (fresh && dataDir.exists()) dataDir.deleteRecursively()
    dataDir.mkdirs()
    val fmt = SimpleDateFormat("HH:mm:ss")
    val log: (String, String) -> Unit = { kind, text -> println("[${fmt.format(Date())}] ${kind.padEnd(16)} $text") }
    val store = JdbcStore(File(dataDir, "zelda_notes.db"))
    val core = ZeldaCore(store, FileAssetSource(wwwDir), dataDir, address, httpPort, "http", log)
    core.initialize()
    val grpc = GrpcEndpoint(core, grpcPort) { println("[grpc] $it") }
    val http = HttpEndpoint(core, httpPort) { println("[http] $it") }
    val dns = DnsEndpoint(FileAssetSource(dnsDir), address, dnsPort, connPort, "porter.local") { println(it) }
    grpc.start()
    http.start()
    dns.start()
    println("READY grpc=$grpcPort http=$httpPort dns=$dnsPort conn=$connPort address=$address")
    Runtime.getRuntime().addShutdownHook(Thread {
        try { dns.stop() } catch (_: Exception) {}
        try { http.stop() } catch (_: Exception) {}
        try { grpc.stop() } catch (_: Exception) {}
        try { core.shutdown() } catch (_: Exception) {}
    })
    while (true) Thread.sleep(60000)
}
