package io.github.trotsvitalya.unboundwatch

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.time.*
import java.util.concurrent.Executors
import org.json.JSONArray
import org.json.JSONObject

data class Point(val kind: String, val at: Long, val value: Int) {
    val day: LocalDate
        get() = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
}

internal data class RecordedSleep(val day: LocalDate, val timeline: SleepTimeline)

val measures =
    setOf(
        "battery",
        "steps",
        "m",
        "kcal",
        "pulse",
        "oxygen",
        "light",
        "deep",
        "rem",
        "sleep",
        "nap",
        "training",
        "gps",
    )

fun estimateHours(readings: List<Point>): Int? {
    val recent = readings.asReversed().filter { it.kind == "battery" }
    val now = recent.firstOrNull() ?: return null
    var prev = now
    for (r in recent.drop(1)) {
        if (r.value < prev.value || prev.at - r.at > 86400000L) break
        val drop = r.value - now.value
        if (now.value !in 0..100 || r.value !in 0..100) return null
        if (drop >= 3 && now.at - r.at >= 3600000L)
            return ((now.at - r.at) * now.value / drop / 3600000).toInt()
        prev = r
    }
    return null
}

class Journal(context: Context) : SQLiteOpenHelper(context, "watch.db", null, 3) {
    val executor = Executors.newSingleThreadExecutor()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE readings(kind TEXT, at INTEGER, value INTEGER, PRIMARY KEY(kind,at))"
        )
        db.execSQL("CREATE INDEX times ON readings(at)")
        createWalks(db)
        createSleepNights(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) createWalks(db)
        if (oldVersion < 3) createSleepNights(db)
    }

    private fun createWalks(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE walks(ended INTEGER PRIMARY KEY, started INTEGER NOT NULL, elapsed INTEGER NOT NULL, metres INTEGER NOT NULL, route TEXT NOT NULL)"
        )
    }

    private fun createSleepNights(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE sleep_nights(day INTEGER PRIMARY KEY, transitions BLOB NOT NULL)")
    }

    internal fun sleepNights(): List<RecordedSleep> =
        readableDatabase
            .rawQuery("SELECT day, transitions FROM sleep_nights ORDER BY day DESC", null)
            .use { rows ->
                buildList {
                    while (rows.moveToNext()) {
                        val timeline = Protocol.sleepTimeline(rows.getBlob(1)) ?: continue
                        add(RecordedSleep(LocalDate.ofEpochDay(rows.getLong(0)), timeline))
                    }
                }
            }

    fun clearHistory() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("readings", null, null)
            db.delete("walks", null, null)
            db.delete("sleep_nights", null, null)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun insert(records: List<Point>, sleepTransitions: ByteArray? = null) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.compileStatement("INSERT OR REPLACE INTO readings VALUES(?,?,?)").use { stmt ->
                for (p in records) {
                    require(
                        p.kind in measures &&
                            p.value in
                                0..when (p.kind) {
                                        "battery",
                                        "oxygen" -> 100
                                        "pulse",
                                        "training" -> 255
                                        "nap",
                                        "sleep",
                                        "light",
                                        "deep",
                                        "rem" -> 1440
                                        else -> 0xffffff
                                    } &&
                            p.at > 0 &&
                            p.at <= System.currentTimeMillis() + 86400000L
                    )
                    stmt.bindString(1, p.kind)
                    stmt.bindLong(2, p.at)
                    stmt.bindLong(3, p.value.toLong())
                    stmt.executeInsert()
                }
            }
            if (sleepTransitions != null) {
                val day = records.first { it.kind == "sleep" }.day.toEpochDay()
                db.execSQL(
                    "INSERT OR REPLACE INTO sleep_nights VALUES(?,?)",
                    arrayOf(day, sleepTransitions),
                )
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun points(since: Long = 0): List<Point> =
        readableDatabase
            .rawQuery(
                "SELECT kind,at,value FROM readings WHERE at>=? ORDER BY at",
                arrayOf(since.toString()),
            )
            .use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add(
                        Point(cursor.getString(0), cursor.getLong(1), cursor.getInt(2))
                    )
                }
            }

    fun overview(): List<Point> {
        val cutoff = System.currentTimeMillis() - 86400000L * 367
        val samples = linkedMapOf<Pair<String, Long>, Point>()
        for (p in points(cutoff)) {
            val bucket =
                when (p.kind) {
                    "training",
                    "gps" -> p.at
                    "pulse",
                    "oxygen",
                    "battery" -> p.at / 60000
                    else -> p.at / 900000
                }
            samples[p.kind to bucket] = p
        }
        return samples.values.sortedBy { it.at }
    }

    fun backup(csv: Boolean): String {
        val data = points()
        if (csv)
            return data.joinToString("\n", prefix = "metric,unix_ms,value\n") {
                "${it.kind},${it.at},${it.value}"
            }
        val rows = JSONArray()
        data.forEach { rows.put(JSONArray().put(it.kind).put(it.at).put(it.value)) }
        return JSONObject().put("unboundwatch", 1).put("readings", rows).toString()
    }

    fun restore(text: String) {
        val root = JSONObject(text)
        require(root.getInt("unboundwatch") == 1)
        val rows = root.getJSONArray("readings")
        insert(
            List(rows.length()) {
                val a = rows.getJSONArray(it)
                Point(a.getString(0), a.getLong(1), a.getInt(2))
            }
        )
    }
}
