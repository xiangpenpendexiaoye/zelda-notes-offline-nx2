package com.zeldanotes.core

import io.grpc.Status
import org.json.JSONArray
import org.json.JSONObject
import org.msgpack.core.MessagePack
import java.io.File
import java.util.ArrayDeque
import java.util.Base64
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong

interface AssetSource {
    fun read(path: String): ByteArray?
    fun exists(path: String): Boolean
}

class FileAssetSource(private val base: File) : AssetSource {
    override fun read(path: String): ByteArray? {
        val f = resolve(path) ?: return null
        return if (f.isFile) f.readBytes() else null
    }

    override fun exists(path: String): Boolean = resolve(path)?.isFile == true

    private fun resolve(path: String): File? {
        val clean = path.trimStart('/')
        val f = File(base, clean).canonicalFile
        val root = base.canonicalFile
        return if (f.path == root.path || f.path.startsWith(root.path + File.separator)) f else null
    }
}

class StatusException(val code: Status.Code, val detail: String) : RuntimeException(detail)

data class Doc(var fields: LinkedHashMap<String, ByteArray>, var create: Double, var update: Double, var file: ByteArray)

private val APP_CONFIGS: Map<String, Map<String, Any?>> = mapOf(
    "virtualAmiiboNumberingIdList" to mapOf("List" to listOf(4, 14, 22, 23, 27, 591, 843, 844, 845, 846, 847, 848, 850, 851, 852, 853,
        854, 856, 857, 858, 859, 860, 892, 921, 1044, 1048, 1049, 1050, 1277, 1279).map { it.toLong() }),
    "sendMessageIntervalInfo2" to mapOf("value" to 1000L)
)

class ZeldaCore(
    val store: Store,
    val www: AssetSource,
    val dataDir: File,
    @Volatile var advertiseHost: String,
    val httpPort: Int = 6678,
    val uploadScheme: String = "http",
    val logSink: (String, String) -> Unit = { _, _ -> }
) {
    companion object {
        const val TENANT = "t-12f3952d-lp1"
        const val USER = "0000000000000001"
        const val SENDER = "tenants/$TENANT/users/$USER/profiles/concierge"
        const val GAME_ID = 2L
    }

    private val lock = Any()
    val started: Double = nowSec()
    val events = ArrayDeque<EventRec>()
    val trail = ArrayList<Map<String, Any?>>()
    val docs = LinkedHashMap<String, Doc>()
    val uploadParts = HashMap<String, ByteArray>()
    val pushes = LinkedBlockingQueue<ByteArray>()
    val seenMethods = HashSet<String>()

    @Volatile var map: Map<String, Any?>? = null
    @Volatile var flags: Map<String, Any?>? = null
    var logins: Long = 0
    var reports = ArrayList<Map<String, Any?>>()
    var scores = ArrayList<Map<String, Any?>>()
    var uploadsMeta = ArrayList<Map<String, Any?>>()
    var flagHistory = ArrayList<Map<String, Any?>>()
    var photos = ArrayList<Map<String, Any?>>()
    var stages = LinkedHashMap<String, StageRec>()
    var playSeconds: Double = 0.0
    var sessions: Long = 0
    var lastSession: String? = null
    var lastActivity: Double = 0.0

    // map sync bookkeeping
    var lastInfo = 0.0
    var lastStart = 0.0
    var lastSay = 0.0
    var lastStage: String? = null
    var mapSyncSession: String? = null
    var prevInfo = 0.0
    private var newestStream = 0
    private val appConfigSeen = HashSet<String>()
    private val docGetSeen = HashSet<String>()

    @Volatile var dnsCounters: Map<String, Long> = emptyMap()

    init {
        dataDir.mkdirs()
        File(dataDir, "uploads").mkdirs()
        File(dataDir, "photos").mkdirs()
        File(dataDir, "reports").mkdirs()
    }

    fun say(kind: String, text: String = "") {
        val rec = EventRec(nowSec(), kind, text.take(2000))
        synchronized(lock) {
            events.addLast(rec)
            while (events.size > 600) events.removeFirst()
        }
        try {
            store.insertEvent(rec.ts, rec.kind, rec.text)
        } catch (_: Exception) {
        }
        try { logSink(rec.kind, rec.text) } catch (_: Exception) {
        }
    }

    fun initialize() {
        // seed docs (same as original server's main)
        seed("user_settings/$USER", linkedMapOf("has_ever_selected_title" to linkedMapOf("2" to true)))
        seed("games/2/user_settings/$USER", linkedMapOf(
            "virtual_amiibo" to linkedMapOf("is_activated" to true),
            "pandemonium" to linkedMapOf("is_activated" to true)
        ))
        loadDocs()
        for ((path, values) in listOf(
            "user_settings/$USER" to linkedMapOf<String, Any?>("has_ever_selected_title" to linkedMapOf<String, Any?>("2" to true)),
            "games/2/user_settings/$USER" to linkedMapOf<String, Any?>(
                "virtual_amiibo" to linkedMapOf<String, Any?>("is_activated" to true),
                "pandemonium" to linkedMapOf<String, Any?>("is_activated" to true)
            )
        )) {
            if (path !in docs) seed(path, values)
        }
        saveDocs()
        reports = loadMapList("reports.json")
        scores = loadMapList("scores.json")
        uploadsMeta = loadMapList("uploads.json")
        val fl = loadAny("flags.json")
        if (fl is Map<*, *> && fl.values.any { it is Map<*, *> && it.containsKey("hex") }) {
            @Suppress("UNCHECKED_CAST")
            flags = fl as Map<String, Any?>
        }
        flagHistory = loadMapList("flags_history.json")
        photos = loadMapList("photos.json")
        val ps = loadAny("playstats.json")
        if (ps is Map<*, *>) {
            playSeconds = (ps["play_seconds"] as? Number)?.toDouble() ?: 0.0
            sessions = (ps["sessions"] as? Number)?.toLong() ?: 0L
        }
        try {
            for (r in store.recentEvents(600)) synchronized(lock) { events.addLast(r) }
            synchronized(lock) { trail.addAll(store.recentTrail(600)) }
            stages = LinkedHashMap(store.loadStages())
        } catch (_: Exception) {
        }
    }

    fun savePlayStats() {
        kvSet("playstats.json", linkedMapOf("play_seconds" to playSeconds, "sessions" to sessions))
    }

    fun shutdown() {
        try { savePlayStats() } catch (_: Exception) {}
        try { saveDocs() } catch (_: Exception) {}
        try { store.close() } catch (_: Exception) {}
    }

    // ------------------------------------------------------------ kv helpers
    fun kvSet(name: String, obj: Any?) {
        try { store.kvSet(name, Json.stringify(obj)) } catch (_: Exception) {}
    }

    fun loadAny(name: String): Any? {
        val s = try { store.kvGet(name) } catch (_: Exception) { null } ?: return null
        return try { jsonToAny(JSONObject("{\"v\":$s}").get("v")) } catch (_: Exception) { null }
    }

    fun loadMapList(name: String): ArrayList<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        val v = loadAny(name)
        if (v is List<*>) {
            for (x in v) if (x is Map<*, *>) {
                val m = LinkedHashMap<String, Any?>()
                for ((k, vv) in x) m[k.toString()] = vv
                out.add(m)
            }
        }
        return out
    }

    fun jsonToAny(o: Any?): Any? = when (o) {
        null, JSONObject.NULL -> null
        is JSONObject -> {
            val m = LinkedHashMap<String, Any?>()
            val it = o.keys()
            while (it.hasNext()) {
                val k = it.next()
                m[k] = jsonToAny(o.opt(k))
            }
            m
        }
        is JSONArray -> {
            val l = ArrayList<Any?>()
            for (i in 0 until o.length()) l.add(jsonToAny(o.opt(i)))
            l
        }
        is Int -> o.toLong()
        else -> o
    }

    // ------------------------------------------------------------ auth / appconfig
    private fun userName(req: ByteArray): String {
        val t = Proto.text(req, 1)
        val id = if (t.startsWith("tenants/") && t.split("/").size > 1) t.split("/")[1] else TENANT
        return "tenants/$id/users/$USER"
    }

    private fun token(req: ByteArray): ByteArray = Proto.concat(
        Proto.fBytes(1, userName(req)),
        Proto.fBytes(2, "local-access-token"),
        Proto.fBytes(3, "local-refresh-token"),
        Proto.fBytes(4, Proto.fInt(1, 24L * 3600L))
    )

    private fun issuePrearrangedUserToken(req: ByteArray): ByteArray {
        synchronized(lock) { logins += 1 }
        lastActivity = nowSec()
        say("login", "the game logged in as ${userName(req)}")
        return Proto.concat(Proto.fBytes(1, Proto.fBytes(1, userName(req))), Proto.fBytes(2, token(req)))
    }

    private fun findApplicationConfig(req: ByteArray): ByteArray {
        val name = Proto.text(req, 2).substringAfterLast("/")
        synchronized(lock) {
            if (appConfigSeen.add(name)) {
                say("appconfig", "requested $name" + if (name !in APP_CONFIGS) "  (UNKNOWN - answered empty)" else "")
            }
        }
        val v = Proto.mapValue(APP_CONFIGS[name] ?: emptyMap())
        return Proto.concat(
            Proto.fBytes(1, Proto.concat(
                Proto.fBytes(1, "tenants/$TENANT/applicationConfigs/$name"),
                Proto.fBytes(3, v)
            )),
            Proto.fBytes(3, v)
        )
    }

    // ------------------------------------------------------------ messaging
    private fun messageItem(kind: String, values: Map<String, Any?>): ByteArray {
        val vals = LinkedHashMap<String, Any?>()
        vals.putAll(values)
        vals["game_id"] = GAME_ID
        val content = Proto.concat(
            Proto.fBytes(1, kind),
            Proto.fBytes(3, Proto.mapValue(vals)),
            Proto.fBytes(4, kind)
        )
        val msg = Proto.concat(
            Proto.fBytes(1, content),
            Proto.fBytes(2, "$SENDER/messages/${uuidHex()}"),
            Proto.fBytes(3, SENDER),
            Proto.fBytes(4, Proto.timestamp())
        )
        return Proto.fBytes(1, msg)
    }

    private fun receiptItem(key: String, recipient: String): ByteArray {
        val r = Proto.concat(
            Proto.fBytes(1, Proto.fBytes(1, key)),
            Proto.fBytes(2, recipient),
            Proto.fBytes(3, "$recipient/receipts/${uuidHex()}"),
            Proto.fBytes(4, Proto.timestamp())
        )
        return Proto.fBytes(2, r)
    }

    private fun uuidHex(): String = UUID.randomUUID().toString().replace("-", "")

    private fun _trailAdd(values: Map<String, Any?>) {
        val pos = (values["player_pos"] as? List<*>) ?: listOf(0L, 0L, 0L)
        val coords = try {
            Triple((pos.getOrNull(0) as Number).toDouble(), (pos.getOrNull(1) as Number).toDouble(), (pos.getOrNull(2) as Number).toDouble())
        } catch (_: Exception) {
            Triple(0.0, 0.0, 0.0)
        }
        val x = coords.first
        val y = coords.second
        val z = coords.third
        val rec = linkedMapOf<String, Any?>(
            "t" to round2(nowSec()), "x" to round2(x), "y" to round2(y), "z" to round2(z),
            "stage" to (values["stage_id"] as? String ?: ""),
            "zone" to (values["zone_id"] as? String ?: ""),
            "child" to truthy(values["is_child"]),
            "indoor" to truthy(values["is_indoor"])
        )
        synchronized(lock) {
            trail.add(rec)
            while (trail.size > 600) trail.removeAt(0)
        }
        try {
            store.insertTrail(rec["t"] as Double, x, y, z, rec["stage"] as String, rec["zone"] as String,
                rec["child"] as Boolean, rec["indoor"] as Boolean)
            store.trimTrail(20000)
        } catch (_: Exception) {
        }
    }

    private fun sendMessage(req: ByteArray): ByteArray {
        val content = Proto.getBytes(req, 3)
        val key = Proto.text(content, 1)
        val kind = Proto.text(content, 4)
        val values = Proto.readMap(Proto.getBytes(content, 3))
        val recipient = Proto.text(req, 2).replaceFirst("tenants/current/", "tenants/$TENANT/")
        if (key.isNotEmpty() && recipient.isNotEmpty()) pushes.offer(receiptItem(key, recipient))
        val now = nowSec()
        lastActivity = now
        if (kind == "map_sync_player_info") {
            val prev = prevInfo
            lastInfo = now
            prevInfo = now
            synchronized(lock) {
                map = Json.jval(values) as? Map<String, Any?>
                _trailAdd(values)
                val sid = values["game_session_id"]?.toString()
                if (!sid.isNullOrEmpty() && sid != lastSession) {
                    lastSession = sid
                    sessions += 1
                }
                if (prev > 0.0 && now - prev > 0.0 && now - prev < 30.0) {
                    playSeconds += now - prev
                }
                if (now.toLong() % 20L == 0L) savePlayStats()
                val st = values["stage_id"] as? String ?: ""
                if (st.isNotEmpty() && st != "LoadSaveData") {
                    val rec = stages.getOrPut(st) { StageRec(now, now, 0) }
                    rec.let { it.last = now; it.n += 1 }
                    try { store.upsertStage(st, rec.first, rec.last, rec.n) } catch (_: Exception) {}
                }
            }
            val stage = values["stage_id"] as? String
            if (stage != lastStage || now - lastSay > 15.0) {
                lastStage = stage
                lastSay = now
                val pos = values["player_pos"]
                say("map sync", "stage $stage zone ${values["zone_id"]}, position $pos" + if (truthy(values["is_child"])) ", child" else "")
            }
        } else if (kind == "map_sync_start_ack") {
            say("map sync", "started (game session ${values["game_session_id"]})")
        } else if (kind == "update_save_data_flags") {
            val f = flagsFromValues(values)
            val curSet = LinkedHashMap<String, Any?>()
            for ((k, v) in f) if (v is Map<*, *> && v.containsKey("set")) curSet[k] = v["set"]
            val snapshot: Map<String, Any?>
            synchronized(lock) {
                val prevFlags = flags
                val prevSet = LinkedHashMap<String, Any?>()
                if (prevFlags != null) for ((k, v) in prevFlags) if (v is Map<*, *> && v.containsKey("set")) prevSet[k] = v["set"]
                val deltas = LinkedHashMap<String, Any?>()
                for ((k, v) in curSet) {
                    if (k in prevSet && prevSet[k].toString() != v.toString()) {
                        val a = (prevSet[k] as? Number)?.toLong() ?: 0L
                        val b = (v as? Number)?.toLong() ?: 0L
                        deltas[k] = b - a
                    }
                }
                if (prevSet.isNotEmpty() && deltas.isNotEmpty()) {
                    flagHistory.add(linkedMapOf("ts" to now, "deltas" to deltas))
                } else if (prevSet.isEmpty()) {
                    flagHistory.add(linkedMapOf("ts" to now, "counts" to curSet))
                }
                while (flagHistory.size > 500) flagHistory.removeAt(0)
                flags = f
                kvSet("flags.json", f)
                kvSet("flags_history.json", flagHistory.takeLast(300))
                try {
                    store.insertFlagsSnapshot(now, Json.stringify(linkedMapOf("flags" to f, "counts" to curSet)))
                    val changes = flagBitChanges(prevFlags, f)
                    if (changes.isNotEmpty()) {
                        val m = map
                        val pp = (m?.get("player_pos") as? List<*>)
                        var px: Double? = null; var py: Double? = null; var pz: Double? = null
                        try {
                            px = (pp?.getOrNull(0) as? Number)?.toDouble()
                            py = (pp?.getOrNull(1) as? Number)?.toDouble()
                            pz = (pp?.getOrNull(2) as? Number)?.toDouble()
                        } catch (_: Exception) {}
                        for ((g, bit, d) in changes) {
                            store.insertFlagChange(now, g, bit, d, (m?.get("stage_id") as? String) ?: "",
                                (m?.get("zone_id") as? String) ?: "", truthy(m?.get("is_child")), px, py, pz)
                        }
                    }
                } catch (_: Exception) {}
            }
            say("save flags", "${f.size} groups, set=$curSet")
        } else {
            say("game message", "$kind ${Json.stringify(Json.jval(values))}")
        }
        return ByteArray(0)
    }

    private fun flagsFromValues(values: Map<String, Any?>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        for ((k, v) in values) {
            when {
                v is ByteArray -> out[k] = linkedMapOf(
                    "nbytes" to v.size.toLong(), "hex" to Json.hex(v),
                    "set" to v.sumOf { Integer.bitCount(it.toInt() and 0xff).toLong() },
                    "bits" to (v.size * 8).toLong()
                )
                v is Map<*, *> && v.size == 1 && v.containsKey("seconds") -> out[k] = v
                else -> out[k] = Json.jval(v)
            }
        }
        return out
    }

    private fun flagSetBitsOf(v: Any?): Set<Int> {
        if (v !is Map<*, *>) return emptySet()
        val h = v["hex"] as? String ?: return emptySet()
        val b = Json.unhex(h) ?: return emptySet()
        val out = HashSet<Int>()
        for (i in b.indices) {
            val x = b[i].toInt() and 0xff
            for (j in 0 until 8) if ((x shr j) and 1 == 1) out.add(i * 8 + j)
        }
        return out
    }

    private fun flagBitChanges(prev: Map<String, Any?>?, cur: Map<String, Any?>?): List<Triple<String, Int, Int>> {
        if (prev == null || cur == null) return emptyList()
        val out = ArrayList<Triple<String, Int, Int>>()
        for ((g, v) in cur) {
            if (v !is Map<*, *> || !v.containsKey("hex")) continue
            val pv = prev[g]
            if (pv !is Map<*, *> || !pv.containsKey("hex")) continue
            val a = flagSetBitsOf(pv)
            val b = flagSetBitsOf(v)
            if (a.isEmpty() || b.isEmpty()) continue
            for (bit in (b - a).sorted()) out.add(Triple(g, bit, 1))
            for (bit in (a - b).sorted()) out.add(Triple(g, bit, -1))
        }
        return out
    }

    private fun flagBitsNow(f: Map<String, Any?>?): Map<String, List<Int>> {
        val out = LinkedHashMap<String, List<Int>>()
        if (f != null) for ((g, v) in f) {
            if (v is Map<*, *> && v.containsKey("hex")) out[g] = flagSetBitsOf(v).sorted()
        }
        return out
    }

    fun recentFlagChanges(limit: Int = 1000): List<Map<String, Any?>> = try { store.recentFlagChanges(limit) } catch (_: Exception) { emptyList() }

    fun collectibleMapRows(): List<Map<String, Any?>> = try { store.collectibleMapRows() } catch (_: Exception) { emptyList() }

    fun receiveMessage(req: ByteArray, emit: (ByteArray) -> Unit, isCancelled: () -> Boolean) {
        val me = synchronized(lock) { newestStream += 1; newestStream }
        emit(Proto.fBytes(3, Proto.fBytes(1, Proto.fInt(1, 3600))))
        try {
            while (!isCancelled()) {
                if (synchronized(lock) { newestStream != me }) break
                var item = pushes.poll(1, TimeUnit.SECONDS)
                if (item == null) {
                    val now = nowSec()
                    if (now - lastInfo > 15.0 && now - lastStart > 15.0) {
                        lastStart = now
                        mapSyncSession = UUID.randomUUID().toString()
                        say("app", "asking for map sync")
                        item = messageItem("map_sync_start", mapOf("porter_session_id" to mapSyncSession))
                    }
                }
                if (item != null) {
                    if (isCancelled() || synchronized(lock) { newestStream != me }) {
                        pushes.offer(item)
                        break
                    }
                    emit(item)
                }
            }
        } catch (_: InterruptedException) {
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------ ugcstore documents
    fun docPath(name: String): String = if (name.contains("/documents/")) name.substringAfter("/documents/") else name

    fun seed(path: String, values: Map<String, Any?>) {
        val now = nowSec()
        val fields = LinkedHashMap<String, ByteArray>()
        for ((k, v) in values) fields[k] = Proto.value(v)
        docs[path] = Doc(fields, now, now, ByteArray(0))
    }

    fun saveDocs() {
        try {
            val out = JSONObject()
            synchronized(lock) {
                for ((p, d) in docs) {
                    val o = JSONObject()
                    val f = JSONObject()
                    for ((k, v) in d.fields) f.put(k, Base64.getEncoder().encodeToString(v))
                    o.put("fields", f)
                    o.put("create", d.create)
                    o.put("update", d.update)
                    if (d.file.isNotEmpty()) o.put("file", Base64.getEncoder().encodeToString(d.file)) else o.put("file", JSONObject.NULL)
                    out.put(p, o)
                }
            }
            store.kvSet("docs.json", out.toString())
        } catch (_: Exception) {
        }
    }

    fun loadDocs() {
        val raw = try { store.kvGet("docs.json") } catch (_: Exception) { null } ?: return
        try {
            val data = JSONObject(raw)
            val it = data.keys()
            synchronized(lock) {
                while (it.hasNext()) {
                    val p = it.next()
                    val d = data.optJSONObject(p) ?: continue
                    val fields = LinkedHashMap<String, ByteArray>()
                    val fo = d.optJSONObject("fields")
                    if (fo != null) {
                        val fit = fo.keys()
                        while (fit.hasNext()) {
                            val k = fit.next()
                            val s = fo.optString(k, "")
                            if (s.isNotEmpty()) fields[k] = Base64.getDecoder().decode(s)
                        }
                    }
                    val fileStr = if (d.isNull("file")) "" else d.optString("file", "")
                    docs[p] = Doc(fields, d.optDouble("create", 0.0), d.optDouble("update", 0.0),
                        if (fileStr.isNotEmpty()) Base64.getDecoder().decode(fileStr) else ByteArray(0))
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun document(path: String): ByteArray {
        val d = docs[path] ?: throw StatusException(Status.Code.NOT_FOUND, "no document $path")
        val fields = LinkedHashMap<String, ByteArray>()
        for ((k, v) in d.fields) fields[k] = v
        return Proto.concat(
            Proto.fBytes(1, "tenants/$TENANT/documents/$path"),
            Proto.fBytes(2, Proto.concat(*fields.map { (k, v) -> Proto.fBytes(1, Proto.concat(Proto.fBytes(1, k), Proto.fBytes(2, v))) }.toTypedArray())),
            Proto.fBytes(3, Proto.timestamp(d.create)),
            Proto.fBytes(4, Proto.timestamp(d.update))
        )
    }

    private fun getDocument(req: ByteArray): ByteArray {
        val path = docPath(Proto.text(req, 1))
        synchronized(lock) {
            if (docGetSeen.add(path)) {
                say("document", "GetDocument $path" + if (path !in docs) "  (MISSING -> 404)" else "")
            }
            return document(path)
        }
    }

    private fun bulkGetDocuments(req: ByteArray): List<ByteArray> {
        val names = Proto.getAllBytes(req, 2).map { docPath(String(it, Charsets.UTF_8)) }
        val miss = names.filter { it !in docs }
        if (miss.isNotEmpty()) say("document", "BulkGet missing: ${miss.take(20).joinToString(", ")}")
        val out = ArrayList<ByteArray>()
        synchronized(lock) {
            for (raw in Proto.getAllBytes(req, 2)) {
                val n = String(raw, Charsets.UTF_8)
                val p = docPath(n)
                val body = if (p in docs) Proto.fBytes(1, document(p)) else Proto.fBytes(2, n)
                out.add(Proto.concat(body, Proto.fBytes(3, Proto.timestamp())))
            }
        }
        return out
    }

    private fun preconditionOk(pre: ByteArray, path: String): Boolean {
        val want = Proto.fields(pre).filter { it.number == 1 }
        if (want.isEmpty()) return true
        val b = (want[0].varint ?: 0L) != 0L
        return b == (path in docs)
    }

    private fun commitDocuments(req: ByteArray): ByteArray {
        val now = nowSec()
        val results = ArrayList<ByteArray>()
        synchronized(lock) {
            for (op in Proto.getAllBytes(req, 2)) {
                val fs = Proto.fields(op)
                if (fs.isEmpty()) continue
                val first = fs[0]
                val kind = first.number
                val body = first.bytes ?: ByteArray(0)
                if (kind == 1) {
                    val doc = Proto.getBytes(body, 1)
                    val path = docPath(Proto.text(doc, 1))
                    // Original: new = {text(e,1): get(e,2) for e in get_all(get(doc,2),1)}
                    val newFields = LinkedHashMap<String, ByteArray>()
                    for (e in Proto.getAllBytes(Proto.getBytes(doc, 2), 1)) {
                        newFields[Proto.text(e, 1)] = Proto.getBytes(e, 2)
                    }
                    val mask = Proto.getAllBytes(Proto.getBytes(body, 2), 1).map { String(it, Charsets.UTF_8).trim('`') }.toSet()
                    if (!preconditionOk(Proto.getBytes(body, 3), path)) {
                        throw StatusException(Status.Code.FAILED_PRECONDITION, "precondition failed: $path")
                    }
                    val old = docs[path]
                    var finalFields = newFields
                    if (old != null && mask.isNotEmpty() && "*" !in mask) {
                        val merged = LinkedHashMap<String, ByteArray>()
                        for ((k, v) in old.fields) if (k !in mask) merged[k] = v
                        for ((k, v) in newFields) if (k in mask) merged[k] = v
                        finalFields = merged
                    }
                    docs[path] = Doc(finalFields, old?.create ?: now, now, old?.file ?: ByteArray(0))
                    val readable = LinkedHashMap<String, Any?>()
                    for ((k, v) in finalFields) readable[k] = Proto.readValue(v)
                    say("document", "$path = ${Json.stringify(Json.jval(readable))}")
                } else if (kind == 2) {
                    val path = docPath(Proto.text(body, 1))
                    if (!preconditionOk(Proto.getBytes(body, 2), path)) {
                        throw StatusException(Status.Code.FAILED_PRECONDITION, "precondition failed: $path")
                    }
                    docs.remove(path)
                    say("document", "$path deleted")
                } else if (kind == 5) {
                    val path = docPath(Proto.text(body, 1))
                    val upId = Proto.text(body, 2).substringAfterLast("/")
                    val data = uploadParts.remove(upId) ?: ByteArray(0)
                    val d = docs.getOrPut(path) { Doc(LinkedHashMap(), now, now, ByteArray(0)) }
                    d.file = data
                    d.update = now
                    val jpeg = if (data.size >= 2 && (data[0].toInt() and 0xff) == 0xff && (data[1].toInt() and 0xff) == 0xd8) ", a JPEG" else ""
                    say("document", "$path: file attached (${data.size} bytes$jpeg)")
                } else {
                    say("document", "operation $kind not known: skipped")
                }
                results.add(Proto.fBytes(1, Proto.fBytes(1, Proto.timestamp(now))))
            }
            saveDocs()
        }
        return Proto.concat(*(results + listOf(Proto.fBytes(2, Proto.timestamp(now)))).toTypedArray())
    }

    private fun runQuery(req: ByteArray): List<ByteArray> {
        val parent = docPath(Proto.text(req, 1)).trimEnd('/')
        val q = Proto.getBytes(req, 2)
        val colls = Proto.getAllBytes(q, 2).map { Proto.text(it, 2) }
        // Python: get(get(q, 5), 1, None) -> varint or empty
        val lm = Proto.getBytes(q, 5)
        val limitField = Proto.find(lm, 1)
        val limit = limitField?.varint
        val base = if (parent.endsWith("/documents") || !parent.contains("/")) "" else parent
        val hits = ArrayList<String>()
        synchronized(lock) {
            for (p in docs.keys) {
                if (base.isNotEmpty() && !p.startsWith("$base/")) continue
                val parts = p.split("/")
                val coll = if (parts.size >= 2) parts[parts.size - 2] else ""
                if (colls.isNotEmpty() && coll !in colls) continue
                hits.add(p)
                if (limit != null && hits.size.toLong() >= limit) break
            }
        }
        say("query", "$colls in $parent: ${hits.size} documents")
        val out = ArrayList<ByteArray>()
        for (p in hits) out.add(Proto.concat(Proto.fBytes(1, document(p)), Proto.fBytes(2, Proto.timestamp())))
        if (out.isEmpty()) out.add(Proto.fBytes(2, Proto.timestamp()))
        return out
    }

    private fun issueUploadUri(req: ByteArray): ByteArray {
        try { say("upload", "IssueUploadUri request: ${Json.stringify(Json.jval(Proto.readMap(req))).take(600)}") } catch (_: Exception) {}
        return Proto.fBytes(1, "$uploadScheme://$advertiseHost:$httpPort/upload/${UUID.randomUUID().toString().replace("-", "")}")
    }

    private fun registerScore(req: ByteArray): ByteArray {
        val sh = Proto.getBytes(req, 1)
        val raw = Proto.text(sh, 1)
        val board = (if (raw.contains("/categories/")) raw.substringAfter("/categories/") else raw).substringBefore("/")
        val ms = Proto.getVarint(sh, 3, 0L)
        val nickname = Proto.readMap(Proto.getBytes(sh, 5))["nickname"]
        val rec = linkedMapOf<String, Any?>(
            "ts" to nowSec(), "board" to board, "ms" to ms,
            "seconds" to Math.round(ms / 1000.0 * 100.0) / 100.0, "nickname" to nickname
        )
        synchronized(lock) {
            scores.add(rec)
            kvSet("scores.json", scores)
        }
        say("leaderboard", "$board: ${"%.2f".format(ms / 1000.0)} s by $nickname")
        return sh
    }

    // ------------------------------------------------------------ RPC dispatch
    private val unary: Map<String, (ByteArray) -> ByteArray> = linkedMapOf(
        "/nn.npln.auth.v1.Auth/IssuePrearrangedUserToken" to { r -> issuePrearrangedUserToken(r) },
        "/nn.npln.auth.v1.Auth/IssueToken" to { r -> Proto.fBytes(1, token(r)) },
        "/nn.npln.auth.v1.Auth/RefreshToken" to { r -> Proto.fBytes(1, token(r)) },
        "/nn.npln.auth.v1.Auth/ValidateToken" to { _ -> ByteArray(0) },
        "/nn.npln.appconfig.v1.Appconfig/FindApplicationConfig" to { r -> findApplicationConfig(r) },
        "/nn.npln.messaging.v1.Messaging/SendMessage" to { r -> sendMessage(r) },
        "/nn.npln.messaging.v1.Messaging/SendAck" to { _ -> ByteArray(0) },
        "/nn.npln.ugcstore.v1.Ugcstore/GetDocument" to { r -> getDocument(r) },
        "/nn.npln.ugcstore.v1.Ugcstore/CommitDocuments" to { r -> commitDocuments(r) },
        "/nn.npln.ugcstore.v1.Ugcstore/IssueUploadUri" to { r -> issueUploadUri(r) },
        "/nn.npln.leaderboard.v1.LeaderboardService/RegisterScore" to { r -> registerScore(r) }
    )
    private val streams: Map<String, (ByteArray) -> List<ByteArray>> = linkedMapOf(
        "/nn.npln.ugcstore.v1.Ugcstore/BulkGetDocuments" to { r -> bulkGetDocuments(r) },
        "/nn.npln.ugcstore.v1.Ugcstore/RunQuery" to { r -> runQuery(r) }
    )

    fun isServerStream(method: String): Boolean = method in streams

    fun markMethodSeen(method: String) {
        synchronized(lock) {
            if (seenMethods.add(method)) say("rpc", method)
        }
    }

    fun handleUnary(method: String, req: ByteArray): ByteArray {
        markMethodSeen(method)
        if (method == "/nn.npln.messaging.v1.Messaging/RecvMessage") {
            throw StatusException(Status.Code.UNIMPLEMENTED, method)
        }
        val fn = unary[method]
        if (fn == null) {
            say("not answered", method)
            throw StatusException(Status.Code.UNIMPLEMENTED, method)
        }
        return try {
            fn(req)
        } catch (e: StatusException) {
            throw e
        } catch (e: Exception) {
            say("error", "${e.javaClass.simpleName}: ${e.message}")
            throw StatusException(Status.Code.INTERNAL, "server error")
        }
    }

    fun handleServerStream(method: String, req: ByteArray): List<ByteArray> {
        markMethodSeen(method)
        val fn = streams[method]
        if (fn == null) {
            say("not answered", method)
            throw StatusException(Status.Code.UNIMPLEMENTED, method)
        }
        return try {
            fn(req)
        } catch (e: StatusException) {
            throw e
        } catch (e: Exception) {
            say("error", "${e.javaClass.simpleName}: ${e.message}")
            throw StatusException(Status.Code.INTERNAL, "server error")
        }
    }

    fun handleRecvMessage(req: ByteArray, emit: (ByteArray) -> Unit, isCancelled: () -> Boolean) {
        markMethodSeen("/nn.npln.messaging.v1.Messaging/RecvMessage")
        receiveMessage(req, emit, isCancelled)
    }

    // ------------------------------------------------------------ HTTP support
    fun fileKind(data: ByteArray): String {
        if (data.size >= 3 && (data[0].toInt() and 0xff) == 0xff && (data[1].toInt() and 0xff) == 0xd8 && (data[2].toInt() and 0xff) == 0xff) return "jpeg"
        if (data.size >= 8 && data.copyOfRange(0, 8).contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a))) return "png"
        if (data.size >= 12 && String(data, 0, 4, Charsets.US_ASCII) == "RIFF" && String(data, 8, 4, Charsets.US_ASCII) == "WEBP") return "webp"
        return "bin"
    }

    fun mimeForKind(kind: String): String = when (kind) {
        "jpeg" -> "image/jpeg"; "png" -> "image/png"; "webp" -> "image/webp"; else -> "application/octet-stream"
    }

    private fun documentSummary(path: String, d: Doc): Map<String, Any?> {
        val fields = LinkedHashMap<String, Any?>()
        for ((k, v) in d.fields) fields[k] = Proto.readValue(v)
        return linkedMapOf(
            "path" to path, "fields" to Json.jval(fields), "create" to d.create, "update" to d.update,
            "file_size" to d.file.size.toLong(), "file_kind" to fileKind(d.file)
        )
    }

    private fun stageNamesFromEvents(): List<String> {
        val out = sortedSetOf<String>()
        try {
            for (r in store.recentEvents(2000)) {
                if (r.kind != "map sync") continue
                val parts = r.text.split(" ")
                if (parts.size >= 2 && parts[0] == "stage" && parts[1] !in listOf("", "LoadSaveData", "zone")) out.add(parts[1])
            }
        } catch (_: Exception) {
        }
        return out.toList()
    }

    fun fullSnapshot(): Map<String, Any?> {
        synchronized(lock) {
            val counters = linkedMapOf<String, Any?>(
                "docs" to docs.size.toLong(), "uploads" to uploadsMeta.size.toLong(),
                "reports" to reports.size.toLong(), "scores" to scores.size.toLong(), "trail" to trail.size.toLong()
            )
            return linkedMapOf(
                "now" to nowSec(), "started" to started, "logins" to logins,
                "play_seconds" to Math.round(playSeconds * 10.0) / 10.0, "sessions" to sessions,
                "counters" to counters,
                "map" to Json.jval(map), "trail" to Json.jval(trail.takeLast(300).toList()),
                "flags" to Json.jval(flags), "flag_bits" to flagBitsNow(flags),
                "flag_changes" to Json.jval(recentFlagChanges(1000)),
                "collectible_map" to Json.jval(collectibleMapRows()),
                "stages" to stages.mapValues { linkedMapOf("first" to it.value.first, "last" to it.value.last, "n" to it.value.n) },
                "stage_log" to stageNamesFromEvents(),
                "flags_history" to Json.jval(flagHistory.takeLast(300).toList()),
                "photos" to Json.jval(photos.takeLast(120).toList()),
                "docs" to docs.map { (p, d) -> documentSummary(p, d) },
                "scores" to Json.jval(scores.takeLast(200).toList()),
                "reports" to Json.jval(reports.takeLast(60).toList()),
                "uploads" to Json.jval(uploadsMeta.takeLast(60).toList()),
                "events" to Json.jval(events.toList().takeLast(150).map { linkedMapOf("ts" to it.ts, "kind" to it.kind, "text" to it.text) })
            )
        }
    }

    fun stateSnapshot(): Map<String, Any?> {
        synchronized(lock) {
            val now = nowSec()
            return linkedMapOf(
                "started" to started, "map" to Json.jval(map), "logins" to logins,
                "docs" to docs.size.toLong(), "uploads" to uploadsMeta.size.toLong(),
                "reports" to reports.size.toLong(), "scores" to scores.size.toLong(), "now" to now,
                "map_age_s" to if (lastInfo > 0.0) now - lastInfo else null
            )
        }
    }

    fun dbInfo(): Map<String, Any?> {
        synchronized(lock) {
            return linkedMapOf(
                "path" to File(dataDir, "zelda_notes.db").absolutePath,
                "counts" to try { store.counts() } catch (_: Exception) { emptyMap<String, Long>() },
                "size_bytes" to try { store.dbSizeBytes() } catch (_: Exception) { 0L }
            )
        }
    }

    fun uiStats(): Map<String, Any?> {
        synchronized(lock) {
            val now = nowSec()
            val m = map
            return linkedMapOf(
                "logins" to logins, "sessions" to sessions,
                "play_seconds" to Math.round(playSeconds * 10.0) / 10.0,
                "docs" to docs.size.toLong(), "uploads" to uploadsMeta.size.toLong(),
                "reports" to reports.size.toLong(), "scores" to scores.size.toLong(),
                "trail" to trail.size.toLong(), "events" to events.size.toLong(),
                "map_age_s" to if (lastInfo > 0.0) now - lastInfo else null,
                "last_activity" to lastActivity,
                "stage" to (m?.get("stage_id") as? String),
                "online" to (lastInfo > 0.0 && now - lastInfo < 30.0)
            )
        }
    }

    fun getUpload(id: String): ByteArray? {
        synchronized(lock) { uploadParts[id]?.let { return it } }
        val f = File(dataDir, "uploads/$id.bin")
        return if (f.isFile) f.readBytes() else null
    }

    fun getDocFile(path: String): ByteArray? = synchronized(lock) { docs[path]?.file?.takeIf { it.isNotEmpty() } }

    fun getPhoto(id: String): ByteArray? {
        val f = File(dataDir, "photos/$id.bin")
        return if (f.isFile) f.readBytes() else null
    }

    data class UploadResult(val code: Int, val range: String?)

    fun uploadChunk(uid: String, body: ByteArray, contentRange: String?): UploadResult {
        var done = false
        var size = 0
        var kind = "bin"
        var range: String? = null
        synchronized(lock) {
            var cur = uploadParts[uid] ?: ByteArray(0)
            var total: Long? = null
            if (contentRange != null && contentRange.startsWith("bytes ")) {
                val spec = contentRange.substring(6)
                val slash = spec.indexOf('/')
                val rng = if (slash >= 0) spec.substring(0, slash) else spec
                val tot = if (slash >= 0) spec.substring(slash + 1) else ""
                if (tot.all { it.isDigit() } && tot.isNotEmpty()) total = tot.toLong()
                if (rng != "*" && rng.contains("-")) {
                    val start = rng.substringBefore("-").toIntOrNull() ?: 0
                    if (start > cur.size) cur += ByteArray(start - cur.size)
                    val end = start + body.size
                    if (end > cur.size) cur = cur.copyOf(end)
                    System.arraycopy(body, 0, cur, start, body.size)
                    uploadParts[uid] = cur
                } else {
                    cur += body
                    uploadParts[uid] = cur
                }
            } else {
                cur = body
                uploadParts[uid] = cur
                total = body.size.toLong()
            }
            done = total != null && cur.size.toLong() >= total
            if (done) {
                val data = uploadParts[uid] ?: cur
                val f = File(dataDir, "uploads/$uid.bin")
                f.parentFile?.mkdirs()
                f.writeBytes(data)
                kind = fileKind(data)
                size = data.size
                uploadsMeta.add(linkedMapOf("ts" to nowSec(), "id" to uid, "size" to data.size.toLong(), "kind" to kind))
                kvSet("uploads.json", uploadsMeta)
            } else {
                range = if (cur.isNotEmpty()) "bytes=0-${cur.size - 1}" else null
            }
        }
        if (done) {
            say("upload", "${uid.take(12)}: $size bytes ($kind)")
            return UploadResult(200, null)
        }
        return UploadResult(308, range)
    }

    fun addPhoto(name: String, data: ByteArray): String {
        val id = "${(nowSec() * 1000).toLong()}${UUID.randomUUID().toString().replace("-", "").take(6)}"
        val f = File(dataDir, "photos/$id.bin")
        f.parentFile?.mkdirs()
        f.writeBytes(data)
        val rec = linkedMapOf<String, Any?>("id" to id, "name" to name.take(80), "ts" to nowSec(),
            "size" to data.size.toLong(), "kind" to fileKind(data))
        synchronized(lock) {
            photos.add(rec)
            kvSet("photos.json", photos)
        }
        say("photo", "${name.take(80)} (${data.size} B, ${fileKind(data)})")
        return id
    }

    fun addCollectibleMap(group: String, bit: Int, itemId: String, placeId: String, source: String, confidence: Double) {
        store.upsertCollectibleMap(group.take(40), bit, itemId.take(80), placeId.take(40), source.take(20), confidence, nowSec())
    }

    fun addPrepo(eventId: String, body: ByteArray) {
        val now = nowSec()
        val safe = eventId.map { if (it.isLetterOrDigit() || it in "-_.") it else '_' }.joinToString("").take(60).ifEmpty { "report" }
        val fn = "${(now * 1000).toLong()}_$safe.bin"
        val decoded: Any? = try {
            MessagePack.newDefaultUnpacker(body).use { u -> msgpackToAny(u.unpackValue()) }
        } catch (e: Exception) {
            linkedMapOf("_msgpack_error" to e.toString(), "_hex_head" to Json.hex(body.take(64).toByteArray()))
        }
        val rec = linkedMapOf<String, Any?>("ts" to now, "event_id" to eventId, "size" to body.size.toLong(),
            "file" to fn, "decoded" to Json.jval(decoded))
        synchronized(lock) {
            reports.add(rec)
            kvSet("reports.json", reports)
            try {
                val f = File(dataDir, "reports/$fn")
                f.parentFile?.mkdirs()
                f.writeBytes(body)
            } catch (_: Exception) {}
        }
        say("play report", "${eventId.ifEmpty { "?" }} (${body.size} bytes)")
    }

    private fun msgpackToAny(v: org.msgpack.value.Value): Any? = when {
        v.isNilValue -> null
        v.isBooleanValue -> v.asBooleanValue().getBoolean()
        v.isIntegerValue -> v.asIntegerValue().asLong()
        v.isFloatValue -> v.asFloatValue().toDouble()
        v.isStringValue -> v.asStringValue().asString()
        v.isBinaryValue -> v.asBinaryValue().asByteArray()
        v.isArrayValue -> v.asArrayValue().list().map { msgpackToAny(it) }
        v.isMapValue -> {
            val m = LinkedHashMap<String, Any?>()
            for ((k, vv) in v.asMapValue().map()) m[msgpackToAny(k).toString()] = msgpackToAny(vv)
            m
        }
        else -> null
    }

    fun clearLogsInMemory() {
        synchronized(lock) { events.clear() }
    }

    private fun round2(v: Double): Double = kotlin.math.round(v * 100.0) / 100.0
    private fun truthy(v: Any?): Boolean = when (v) {
        null -> false
        is Boolean -> v
        is Number -> v.toLong() != 0L
        is String -> v.isNotEmpty() && v != "false"
        else -> true
    }

}
