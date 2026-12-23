package com.instinct.breakthrough.spike

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Everything the app knows, in two plain text files in the app's private storage.
 * No database, no network, no permission.
 *
 * events.log: one line per thing that happened, as it happens.
 *   <epoch>\t<HH:mm:ss.SSS>  <TAG>  <detail>
 * calls.tsv: one line per screened call.
 */
object CallLog {

    private const val CALLS = "calls.tsv"
    private const val EVENTS = "events.log"
    private const val LAST = "last-event.ts"
    private const val NOTIFS = "notifications.count"

    data class Entry(val time: Long, val number: String, val presentation: String, val direction: String)

    private fun f(ctx: Context, name: String) = File(ctx.filesDir, name)

    fun stamp(t: Long): String = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(t))
    fun stampMs(t: Long): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(t))

    private fun clean(s: String): String = s.replace("\t", " ").replace("\n", " ")

    private fun append(ctx: Context, name: String, line: String) {
        try {
            val file = f(ctx, name)
            file.appendText(line + "\n")
            if (file.length() > 60000L) {
                val keep = file.readLines().takeLast(400)
                file.writeText(keep.joinToString("\n") + "\n")
            }
        } catch (t: Throwable) {
            // nothing useful to do if the disk is gone
        }
    }

    /** Record one thing that happened, right now. */
    fun event(ctx: Context, tag: String, detail: String) {
        val now = System.currentTimeMillis()
        append(ctx, EVENTS, now.toString() + "\t" + stampMs(now) + "  " + tag + "  " + clean(detail))
        try { f(ctx, LAST).writeText(now.toString()) } catch (t: Throwable) { }
    }

    private fun eventLines(ctx: Context): List<String> {
        val file = f(ctx, EVENTS)
        if (!file.exists()) return emptyList()
        return try { file.readLines().filter { it.isNotBlank() } } catch (t: Throwable) { emptyList() }
    }

    private fun visible(line: String): String = line.substringAfter("\t", line)

    private fun epochOf(line: String): Long = line.substringBefore("\t").toLongOrNull() ?: 0L

    /** Newest last, so the last line is the most recent thing that happened. */
    fun recentEvents(ctx: Context, n: Int): List<String> =
        eventLines(ctx).takeLast(n).map { visible(it) }

    fun allEvents(ctx: Context): List<String> = eventLines(ctx).map { visible(it) }

    fun lastEventTime(ctx: Context): Long {
        try {
            val file = f(ctx, LAST)
            if (file.exists()) return file.readText().trim().toLongOrNull() ?: 0L
        } catch (t: Throwable) { }
        return 0L
    }

    /** Epoch of the first event whose text contains [needle], or 0 if none. */
    fun firstEventTime(ctx: Context, needle: String): Long {
        for (line in eventLines(ctx)) {
            if (visible(line).contains(needle, ignoreCase = true)) return epochOf(line)
        }
        return 0L
    }

    fun hasEvent(ctx: Context, needle: String): Boolean = firstEventTime(ctx, needle) > 0L

    // ---------- screened calls ----------

    fun add(ctx: Context, e: Entry) {
        try {
            val line = listOf(e.time.toString(), clean(e.number), clean(e.presentation), clean(e.direction)).joinToString("\t")
            append(ctx, CALLS, line)
        } catch (t: Throwable) { }
    }

    fun read(ctx: Context): List<Entry> {
        val file = f(ctx, CALLS)
        if (!file.exists()) return emptyList()
        val out = ArrayList<Entry>()
        try {
            file.forEachLine { line ->
                val p = line.split("\t")
                if (p.size >= 4) out.add(Entry(p[0].toLongOrNull() ?: 0L, p[1], p[2], p[3]))
            }
        } catch (t: Throwable) {
            return emptyList()
        }
        return out.reversed()
    }

    fun clear(ctx: Context) {
        try { f(ctx, CALLS).delete() } catch (t: Throwable) { }
    }

    // ---------- notification listener ----------

    fun bumpNotification(ctx: Context) {
        try {
            val file = f(ctx, NOTIFS)
            val n = if (file.exists()) (file.readText().trim().toIntOrNull() ?: 0) else 0
            file.writeText((n + 1).toString())
        } catch (t: Throwable) { }
    }

    fun notificationCount(ctx: Context): Int {
        return try {
            val file = f(ctx, NOTIFS)
            if (file.exists()) file.readText().trim().toIntOrNull() ?: 0 else 0
        } catch (t: Throwable) { 0 }
    }
}
