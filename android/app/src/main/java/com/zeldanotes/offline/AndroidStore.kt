package com.zeldanotes.offline

import android.database.DatabaseUtils
import android.database.sqlite.SQLiteDatabase
import com.zeldanotes.core.EventRec
import com.zeldanotes.core.StageRec
import com.zeldanotes.core.Store
import com.zeldanotes.core.nowSec
import java.io.File

class AndroidStore(private val dbFile: File) : Store {
    private val db: SQLiteDatabase

    init {
        dbFile.parentFile?.mkdirs()
        db = SQLiteDatabase.openOrCreateDatabase(dbFile, null)
        try { db.enableWriteAheadLogging() } catch (_: Exception) {}
        db.execSQL("PRAGMA synchronous=NORMAL")
        db.execSQL("CREATE TABLE IF NOT EXISTS kv (key TEXT PRIMARY KEY, value TEXT NOT NULL, updated_at REAL NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS events (id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL NOT NULL, kind TEXT NOT NULL, text TEXT)")
        db.execSQL("CREATE TABLE IF NOT EXISTS trail (id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL NOT NULL, x REAL, y REAL, z REAL, stage TEXT, zone TEXT, child INTEGER, indoor INTEGER)")
        db.execSQL("CREATE TABLE IF NOT EXISTS stages (stage TEXT PRIMARY KEY, first REAL NOT NULL, last REAL NOT NULL, n INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS flags_snapshots (id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL NOT NULL, json TEXT NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS flag_changes (id INTEGER PRIMARY KEY AUTOINCREMENT, ts REAL NOT NULL, group_name TEXT NOT NULL, bit INTEGER NOT NULL, direction INTEGER NOT NULL, stage TEXT, zone TEXT, is_child INTEGER, px REAL, py REAL, pz REAL, UNIQUE(ts, group_name, bit, direction))")
        db.execSQL("CREATE TABLE IF NOT EXISTS collectible_map (group_name TEXT NOT NULL, bit INTEGER NOT NULL, item_id TEXT NOT NULL, place_id TEXT, source TEXT, confidence REAL, updated_at REAL, PRIMARY KEY(group_name, bit))")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_events_ts ON events(ts)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_trail_ts ON trail(ts)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_flag_changes_ts ON flag_changes(ts)")
    }

    @Synchronized override fun kvGet(key: String): String? {
        db.rawQuery("SELECT value FROM kv WHERE key=?", arrayOf(key)).use { c ->
            return if (c.moveToFirst()) c.getString(0) else null
        }
    }

    @Synchronized override fun kvSet(key: String, value: String) {
        // INSERT OR REPLACE works on every Android SQLite version (UPSERT syntax needs 3.24+).
        db.execSQL("INSERT OR REPLACE INTO kv(key,value,updated_at) VALUES(?,?,?)",
            arrayOf<Any>(key, value, nowSec()))
    }

    @Synchronized override fun insertEvent(ts: Double, kind: String, text: String) {
        db.execSQL("INSERT INTO events(ts,kind,text) VALUES(?,?,?)", arrayOf<Any>(ts, kind, text))
    }

    @Synchronized override fun recentEvents(limit: Int): List<EventRec> {
        val out = ArrayList<EventRec>()
        db.rawQuery("SELECT ts,kind,text FROM events ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) out.add(EventRec(c.getDouble(0), c.getString(1) ?: "", c.getString(2) ?: ""))
        }
        out.reverse()
        return out
    }

    @Synchronized override fun insertTrail(ts: Double, x: Double, y: Double, z: Double, stage: String, zone: String, child: Boolean, indoor: Boolean) {
        db.execSQL("INSERT INTO trail(ts,x,y,z,stage,zone,child,indoor) VALUES(?,?,?,?,?,?,?,?)",
            arrayOf<Any>(ts, x, y, z, stage, zone, if (child) 1 else 0, if (indoor) 1 else 0))
    }

    @Synchronized override fun trimTrail(keep: Int) {
        db.execSQL("DELETE FROM trail WHERE id IN (SELECT id FROM trail ORDER BY id DESC LIMIT -1 OFFSET ?)", arrayOf<Any>(keep))
    }

    @Synchronized override fun recentTrail(limit: Int): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        db.rawQuery("SELECT ts,x,y,z,stage,zone,child,indoor FROM trail ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) {
                out.add(linkedMapOf(
                    "t" to c.getDouble(0), "x" to c.getDouble(1), "y" to c.getDouble(2), "z" to c.getDouble(3),
                    "stage" to (c.getString(4) ?: ""), "zone" to (c.getString(5) ?: ""),
                    "child" to (c.getInt(6) != 0), "indoor" to (c.getInt(7) != 0)
                ))
            }
        }
        out.reverse()
        return out
    }

    @Synchronized override fun upsertStage(stage: String, first: Double, last: Double, n: Long) {
        db.execSQL("INSERT OR IGNORE INTO stages(stage,first,last,n) VALUES(?,?,?,?)",
            arrayOf<Any>(stage, first, last, n))
        db.execSQL("UPDATE stages SET last=?, n=? WHERE stage=?", arrayOf<Any>(last, n, stage))
    }

    @Synchronized override fun loadStages(): Map<String, StageRec> {
        val out = LinkedHashMap<String, StageRec>()
        db.rawQuery("SELECT stage,first,last,n FROM stages", null).use { c ->
            while (c.moveToNext()) out[c.getString(0)] = StageRec(c.getDouble(1), c.getDouble(2), c.getLong(3))
        }
        return out
    }

    @Synchronized override fun insertFlagsSnapshot(ts: Double, json: String) {
        db.execSQL("INSERT INTO flags_snapshots(ts,json) VALUES(?,?)", arrayOf<Any>(ts, json))
    }

    @Synchronized override fun insertFlagChange(ts: Double, group: String, bit: Int, direction: Int, stage: String, zone: String,
                                               isChild: Boolean, px: Double?, py: Double?, pz: Double?) {
        db.execSQL("INSERT OR IGNORE INTO flag_changes(ts,group_name,bit,direction,stage,zone,is_child,px,py,pz) VALUES(?,?,?,?,?,?,?,?,?,?)",
            arrayOf<Any?>(ts, group, bit, direction, stage, zone, if (isChild) 1 else 0, px, py, pz))
    }

    @Synchronized override fun recentFlagChanges(limit: Int): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        db.rawQuery("SELECT ts,group_name,bit,direction,stage,zone,is_child,px,py,pz FROM flag_changes ORDER BY id DESC LIMIT ?", arrayOf(limit.toString())).use { c ->
            while (c.moveToNext()) {
                out.add(linkedMapOf(
                    "ts" to c.getDouble(0), "group_name" to c.getString(1), "bit" to c.getLong(2),
                    "direction" to c.getLong(3), "stage" to c.getString(4), "zone" to c.getString(5),
                    "is_child" to c.getLong(6),
                    "px" to if (c.isNull(7)) null else c.getDouble(7),
                    "py" to if (c.isNull(8)) null else c.getDouble(8),
                    "pz" to if (c.isNull(9)) null else c.getDouble(9)
                ))
            }
        }
        out.reverse()
        return out
    }

    @Synchronized override fun upsertCollectibleMap(group: String, bit: Int, itemId: String, placeId: String, source: String,
                                                   confidence: Double, updatedAt: Double) {
        db.execSQL("INSERT OR REPLACE INTO collectible_map(group_name,bit,item_id,place_id,source,confidence,updated_at) VALUES(?,?,?,?,?,?,?)",
            arrayOf<Any>(group, bit, itemId, placeId, source, confidence, updatedAt))
    }

    @Synchronized override fun collectibleMapRows(): List<Map<String, Any?>> {
        val out = ArrayList<Map<String, Any?>>()
        db.rawQuery("SELECT group_name,bit,item_id,place_id,source,confidence,updated_at FROM collectible_map", null).use { c ->
            while (c.moveToNext()) {
                out.add(linkedMapOf(
                    "group_name" to c.getString(0), "bit" to c.getLong(1), "item_id" to c.getString(2),
                    "place_id" to c.getString(3), "source" to c.getString(4), "confidence" to c.getDouble(5),
                    "updated_at" to c.getDouble(6)
                ))
            }
        }
        return out
    }

    @Synchronized override fun counts(): Map<String, Long> {
        val out = LinkedHashMap<String, Long>()
        for (t in listOf("kv", "events", "trail", "stages", "flags_snapshots", "flag_changes", "collectible_map")) {
            out[t] = try { DatabaseUtils.longForQuery(db, "SELECT COUNT(*) FROM $t", null) } catch (_: Exception) { 0L }
        }
        return out
    }

    override fun dbSizeBytes(): Long = if (dbFile.exists()) dbFile.length() else 0L

    @Synchronized fun checkpoint() {
        try { db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() } } catch (_: Exception) {}
    }

    @Synchronized override fun close() {
        try { db.close() } catch (_: Exception) {}
    }
}
