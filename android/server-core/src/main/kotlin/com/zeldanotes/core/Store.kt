package com.zeldanotes.core

import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

data class EventRec(val ts: Double, val kind: String, val text: String)
data class StageRec(var first: Double, var last: Double, var n: Long)

interface Store {
    fun kvGet(key: String): String?
    fun kvSet(key: String, value: String)
    fun insertEvent(ts: Double, kind: String, text: String)
    fun recentEvents(limit: Int): List<EventRec>
    fun insertTrail(ts: Double, x: Double, y: Double, z: Double, stage: String, zone: String, child: Boolean, indoor: Boolean)
    fun trimTrail(keep: Int)
    fun recentTrail(limit: Int): List<Map<String, Any?>>
    fun upsertStage(stage: String, first: Double, last: Double, n: Long)
    fun loadStages(): Map<String, StageRec>
    fun insertFlagsSnapshot(ts: Double, json: String)
    fun insertFlagChange(ts: Double, group: String, bit: Int, direction: Int, stage: String, zone: String,
                         isChild: Boolean, px: Double?, py: Double?, pz: Double?)
    fun recentFlagChanges(limit: Int): List<Map<String, Any?>>
    fun upsertCollectibleMap(group: String, bit: Int, itemId: String, placeId: String, source: String,
                             confidence: Double, updatedAt: Double)
    fun collectibleMapRows(): List<Map<String, Any?>>
    fun counts(): Map<String, Long>
    fun dbSizeBytes(): Long
    fun close()
}

/**
 * JVM implementation used by dev-harness and tests. The Android app supplies an
 * android.database.sqlite implementation of the same small interface.
 */
class JdbcStore(private val dbFile: File) : Store {
    private val conn: Connection

    init {
        dbFile.parentFile?.mkdirs()
        Class.forName("org.sqlite.JDBC")
        conn = DriverManager.getConnection("jdbc:sqlite:${dbFile.absolutePath}")
        conn.createStatement().use { st ->
            st.execute("PRAGMA journal_mode=WAL")
            st.execute("PRAGMA synchronous=NORMAL")
            st.execute("PRAGMA busy_timeout=15000")
            st.execute("CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT NOT NULL, updated_at REAL NOT NULL)")
            st.execute("CREATE TABLE IF NOT EXISTS events (id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL NOT NULL, kind TEXT NOT NULL, text TEXT)")
            st.execute("CREATE TABLE IF NOT EXISTS trail (id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL NOT NULL, x REAL, y REAL, z REAL, stage TEXT, zone TEXT, child INTEGER, indoor INTEGER)")
            st.execute("CREATE TABLE IF NOT EXISTS stages (stage TEXT PRIMARY KEY, first REAL NOT NULL, last REAL NOT NULL, n INTEGER NOT NULL)")
            st.execute("CREATE TABLE IF NOT EXISTS flags_snapshots (id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL NOT NULL, json TEXT NOT NULL)")
            st.execute("CREATE TABLE IF NOT EXISTS flag_changes (id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL NOT NULL, group_name TEXT NOT NULL, bit INTEGER NOT NULL, direction INTEGER NOT NULL, stage TEXT, zone TEXT, is_child INTEGER, px REAL, py REAL, pz REAL, UNIQUE(ts, group_name, bit, direction))")
            st.execute("CREATE TABLE IF NOT EXISTS collectible_map (group_name TEXT NOT NULL, bit INTEGER NOT NULL, item_id TEXT NOT NULL, place_id TEXT, source TEXT, confidence REAL, updated_at REAL, PRIMARY KEY(group_name, bit))")
            st.execute("CREATE INDEX IF NOT EXISTS idx_events_ts ON events(ts)")
            st.execute("CREATE INDEX IF NOT EXISTS idx_trail_ts ON trail(ts)")
            st.execute("CREATE INDEX IF NOT EXISTS idx_flag_changes_ts ON flag_changes(ts)")
        }
    }

    @Synchronized override fun kvGet(key: String): String? =
        conn.prepareStatement("SELECT value FROM kv WHERE key=?").use { ps ->
            ps.setString(1, key)
            ps.executeQuery().use { rs -> if (rs.next()) rs.getString(1) else null }
        }

    @Synchronized override fun kvSet(key: String, value: String) {
        conn.prepareStatement("INSERT INTO kv(key,value,updated_at) VALUES(?,?,?) ON CONFLICT(key) DO UPDATE SET value=excluded.value, updated_at=excluded.updated_at").use { ps ->
            ps.setString(1, key)
            ps.setString(2, value)
            ps.setDouble(3, nowSec())
            ps.executeUpdate()
        }
    }

    @Synchronized override fun insertEvent(ts: Double, kind: String, text: String) {
        conn.prepareStatement("INSERT INTO events(ts,kind,text) VALUES(?,?,?)").use { ps ->
            ps.setDouble(1, ts)
            ps.setString(2, kind)
            ps.setString(3, text)
            ps.executeUpdate()
        }
    }

    @Synchronized override fun recentEvents(limit: Int): List<EventRec> {
        val out = ArrayList<EventRec>()
        conn.prepareStatement("SELECT ts,kind,text FROM events ORDER BY id DESC LIMIT ?").use { ps ->
            ps.setInt(1, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(EventRec(rs.getDouble(1), rs.getString(2), rs.getString(3) ?: ""))
            }
        }
        out.reverse()
        return out
    }

    @Synchronized override fun insertTrail(ts: Double, x: Double, y: Double, z: Double, stage: String, zone: String, child: Boolean, indoor: Boolean) {
        conn.prepareStatement("INSERT INTO trail(ts,x,y,z,stage,zone,child,indoor) VALUES(?,?,?,?,?,?,?,?)").use { ps ->
            ps.setDouble(1, ts)
            ps.setDouble(2, x)
            ps.setDouble(3, y)
            ps.setDouble(4, z)
            ps.setString(5, stage)
            ps.setString(6, zone)
            ps.setInt(7, if (child) 1 else 0)
            ps.setInt(8, if (indoor) 1 else 0)
            ps.executeUpdate()
        }
    }

    @Synchronized override fun trimTrail(keep: Int) {
        conn.prepareStatement("DELETE FROM trail WHERE id IN (SELECT id FROM trail ORDER BY id DESC LIMIT -1 OFFSET ?)").use { ps ->
            ps.setInt(1, keep)
            ps.executeUpdate()
        }
    }

    @Synchronized override fun recentTrail(limit: Int): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        conn.prepareStatement("SELECT ts,x,y,z,stage,zone,child,indoor FROM trail ORDER BY id DESC LIMIT ?").use { ps ->
            ps.setInt(1, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) {
                    out.add(linkedMapOf(
                        "t" to rs.getDouble(1), "x" to rs.getDouble(2), "y" to rs.getDouble(3), "z" to rs.getDouble(4),
                        "stage" to (rs.getString(5) ?: ""), "zone" to (rs.getString(6) ?: ""),
                        "child" to (rs.getInt(7) != 0), "indoor" to (rs.getInt(8) != 0)
                    ))
                }
            }
        }
        out.reverse()
        return out
    }

    @Synchronized override fun upsertStage(stage: String, first: Double, last: Double, n: Long) {
        conn.prepareStatement("INSERT INTO stages(stage,first,last,n) VALUES(?,?,?,?) ON CONFLICT(stage) DO UPDATE SET last=excluded.last, n=excluded.n").use { ps ->
            ps.setString(1, stage)
            ps.setDouble(2, first)
            ps.setDouble(3, last)
            ps.setLong(4, n)
            ps.executeUpdate()
        }
    }

    @Synchronized override fun loadStages(): Map<String, StageRec> {
        val out = LinkedHashMap<String, StageRec>()
        conn.prepareStatement("SELECT stage,first,last,n FROM stages").use { ps ->
            ps.executeQuery().use { rs ->
                while (rs.next()) out[rs.getString(1)] = StageRec(rs.getDouble(2), rs.getDouble(3), rs.getLong(4))
            }
        }
        return out
    }

    @Synchronized override fun insertFlagsSnapshot(ts: Double, json: String) {
        conn.prepareStatement("INSERT INTO flags_snapshots(ts,json) VALUES(?,?)").use { ps ->
            ps.setDouble(1, ts)
            ps.setString(2, json)
            ps.executeUpdate()
        }
    }

    @Synchronized override fun insertFlagChange(ts: Double, group: String, bit: Int, direction: Int, stage: String, zone: String,
                                               isChild: Boolean, px: Double?, py: Double?, pz: Double?) {
        conn.prepareStatement("INSERT OR IGNORE INTO flag_changes(ts,group_name,bit,direction,stage,zone,is_child,px,py,pz) VALUES(?,?,?,?,?,?,?,?,?,?)").use { ps ->
            ps.setDouble(1, ts)
            ps.setString(2, group)
            ps.setInt(3, bit)
            ps.setInt(4, direction)
            ps.setString(5, stage)
            ps.setString(6, zone)
            ps.setInt(7, if (isChild) 1 else 0)
            if (px == null) ps.setNull(8, java.sql.Types.REAL) else ps.setDouble(8, px)
            if (py == null) ps.setNull(9, java.sql.Types.REAL) else ps.setDouble(9, py)
            if (pz == null) ps.setNull(10, java.sql.Types.REAL) else ps.setDouble(10, pz)
            ps.executeUpdate()
        }
    }

    @Synchronized override fun recentFlagChanges(limit: Int): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        conn.prepareStatement("SELECT ts,group_name,bit,direction,stage,zone,is_child,px,py,pz FROM flag_changes ORDER BY id DESC LIMIT ?").use { ps ->
            ps.setInt(1, limit)
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(rowMap(rs))
            }
        }
        out.reverse()
        return out
    }

    private fun rowMap(rs: ResultSet): Map<String, Any?> = linkedMapOf(
        "ts" to rs.getDouble(1), "group_name" to rs.getString(2), "bit" to rs.getLong(3),
        "direction" to rs.getLong(4), "stage" to rs.getString(5), "zone" to rs.getString(6),
        "is_child" to rs.getLong(7), "px" to rs.getObject(8), "py" to rs.getObject(9), "pz" to rs.getObject(10)
    )

    @Synchronized override fun upsertCollectibleMap(group: String, bit: Int, itemId: String, placeId: String, source: String,
                                                   confidence: Double, updatedAt: Double) {
        conn.prepareStatement("INSERT INTO collectible_map(group_name,bit,item_id,place_id,source,confidence,updated_at) VALUES(?,?,?,?,?,?,?) ON CONFLICT(group_name,bit) DO UPDATE SET item_id=excluded.item_id, place_id=excluded.place_id, source=excluded.source, confidence=excluded.confidence, updated_at=excluded.updated_at").use { ps ->
            ps.setString(1, group)
            ps.setInt(2, bit)
            ps.setString(3, itemId)
            ps.setString(4, placeId)
            ps.setString(5, source)
            ps.setDouble(6, confidence)
            ps.setDouble(7, updatedAt)
            ps.executeUpdate()
        }
    }

    @Synchronized override fun collectibleMapRows(): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        conn.prepareStatement("SELECT group_name,bit,item_id,place_id,source,confidence,updated_at FROM collectible_map").use { ps ->
            ps.executeQuery().use { rs ->
                while (rs.next()) out.add(linkedMapOf(
                    "group_name" to rs.getString(1), "bit" to rs.getLong(2), "item_id" to rs.getString(3),
                    "place_id" to rs.getString(4), "source" to rs.getString(5), "confidence" to rs.getDouble(6),
                    "updated_at" to rs.getDouble(7)
                ))
            }
        }
        return out
    }

    @Synchronized override fun counts(): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (t in listOf("kv", "events", "trail", "stages", "flags_snapshots", "flag_changes", "collectible_map")) {
            conn.prepareStatement("SELECT COUNT(*) FROM $t").use { ps ->
                ps.executeQuery().use { rs -> out[t] = if (rs.next()) rs.getLong(1) else 0L }
            }
        }
        return out
    }

    override fun dbSizeBytes(): Long = if (dbFile.exists()) dbFile.length() else 0L

    @Synchronized override fun close() {
        try { conn.close() } catch (_: Exception) { }
    }
}
