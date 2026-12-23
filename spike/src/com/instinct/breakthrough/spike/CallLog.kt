package com.instinct.breakthrough.spike

import android.content.Context
import java.io.File

/**
 * Dead simple on-device log. No database, no permissions, nothing leaves the phone.
 * One tab separated line per screened call: time, number, presentation, direction.
 */
object CallLog {

    private const val CALLS = "calls.tsv"
    private const val NOTIFS = "notifications.count"

    data class Entry(val time: Long, val number: String, val presentation: String, val direction: String)

    private fun callsFile(ctx: Context) = File(ctx.filesDir, CALLS)
    private fun notifFile(ctx: Context) = File(ctx.filesDir, NOTIFS)

    private fun clean(s: String): String = s.replace("\t", " ").replace("\n", " ")

    fun add(ctx: Context, e: Entry) {
        try {
            val line = listOf(e.time.toString(), clean(e.number), clean(e.presentation), clean(e.direction)).joinToString("\t")
            callsFile(ctx).appendText(line + "\n")
        } catch (t: Throwable) {
            // a spike that cannot log is still worth running; ignore
        }
    }

    fun read(ctx: Context): List<Entry> {
        val f = callsFile(ctx)
        if (!f.exists()) return emptyList()
        val out = ArrayList<Entry>()
        try {
            f.forEachLine { line ->
                val p = line.split("\t")
                if (p.size >= 4) {
                    out.add(Entry(p[0].toLongOrNull() ?: 0L, p[1], p[2], p[3]))
                }
            }
        } catch (t: Throwable) {
            return emptyList()
        }
        return out.reversed()
    }

    fun clear(ctx: Context) {
        try { callsFile(ctx).delete() } catch (t: Throwable) { }
    }

    fun bumpNotification(ctx: Context) {
        try {
            val f = notifFile(ctx)
            val n = if (f.exists()) (f.readText().trim().toIntOrNull() ?: 0) else 0
            f.writeText((n + 1).toString())
        } catch (t: Throwable) { }
    }

    fun notificationCount(ctx: Context): Int {
        return try {
            val f = notifFile(ctx)
            if (f.exists()) f.readText().trim().toIntOrNull() ?: 0 else 0
        } catch (t: Throwable) { 0 }
    }
}
