package com.instinct.breakthrough.spike

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Breakthrough spike, build 2. Answers one question on a real phone:
 * can this app hold the Call Screening role and read the incoming number?
 *
 * Build 2 is a diagnostic build. It records the moment the screening service is created and
 * bound, writes every event to a plain text file as it happens, keeps a second independent
 * path that sees calls happen at all, and shows all of it on one screen.
 */
class MainActivity : Activity() {

    private lateinit var lastEventText: TextView
    private lateinit var deviceText: TextView
    private lateinit var roleText: TextView
    private lateinit var notifText: TextView
    private lateinit var pathText: TextView
    private lateinit var summaryText: TextView
    private lateinit var callsText: TextView
    private lateinit var rawText: TextView

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speakPending = false

    private val handler = Handler(Looper.getMainLooper())
    // Re-reads the log every second while the screen is open, so a call that arrives
    // while the app is in front of you shows up without pressing anything.
    private val ticker = object : Runnable {
        override fun run() {
            refresh()
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(buildUi())
        tts = TextToSpeech(this) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady && speakPending) {
                speakPending = false
                speak()
            }
        }
        CallLog.event(this, "APP", "screen opened, build 2, API " + Build.VERSION.SDK_INT)
        startWatch()
        askPermissions()
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroy() {
        try { tts?.shutdown() } catch (t: Throwable) { }
        super.onDestroy()
    }

    // ---------- screen ----------

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun title(s: String): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = 22f
        t.setPadding(0, dp(4), 0, dp(6))
        return t
    }

    private fun heading(s: String): TextView {
        val t = TextView(this)
        t.text = s
        t.textSize = 17f
        t.setPadding(0, dp(20), 0, dp(4))
        return t
    }

    private fun body(): TextView {
        val t = TextView(this)
        t.textSize = 14f
        t.setPadding(0, dp(2), 0, dp(2))
        return t
    }

    private fun button(label: String, action: () -> Unit): Button {
        val b = Button(this)
        b.text = label
        b.isAllCaps = false
        b.setOnClickListener { action() }
        return b
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this)
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(16), dp(16), dp(28))
        scroll.addView(root)

        root.addView(title("Breakthrough spike"))
        root.addView(body().apply {
            text = "One question: can this app hold the Call Screening role and read the incoming number, " +
                "so a chosen contact can break through Do Not Disturb?"
        })

        // The prominent line: if this time stops moving, the screen is stale.
        lastEventText = TextView(this)
        lastEventText.textSize = 20f
        lastEventText.setTypeface(Typeface.DEFAULT_BOLD)
        lastEventText.setPadding(dp(10), dp(10), dp(10), dp(10))
        lastEventText.setTextColor(0xFF0B5FFF.toInt())
        root.addView(lastEventText)

        root.addView(heading("This device"))
        deviceText = body(); root.addView(deviceText)

        root.addView(heading("Call Screening role"))
        roleText = body(); root.addView(roleText)

        root.addView(heading("Notification access"))
        notifText = body(); root.addView(notifText)

        root.addView(heading("Second path: does the phone report calls at all"))
        pathText = body(); root.addView(pathText)

        root.addView(button("Request Call Screening role") { requestRole() })
        root.addView(button("Open notification access settings") { openNotificationAccess() })
        root.addView(button("Open default apps settings (fallback)") { openDefaultApps() })
        root.addView(button("Refresh") { refresh() })
        root.addView(button("Speak summary") { speak() })
        root.addView(button("Copy log to clipboard") { copyLog() })

        root.addView(heading("What the spike found"))
        summaryText = body(); root.addView(summaryText)

        root.addView(heading("Calls screened"))
        callsText = body(); root.addView(callsText)
        root.addView(button("Clear call log") {
            CallLog.clear(this)
            refresh()
        })

        root.addView(heading("Raw log, last 14 entries"))
        rawText = TextView(this)
        rawText.textSize = 11f
        rawText.typeface = Typeface.MONOSPACE
        rawText.setPadding(dp(6), dp(6), dp(6), dp(6))
        root.addView(rawText)

        return scroll
    }

    // ---------- state ----------

    private fun yes(b: Boolean): String = if (b) "yes" else "no"

    private fun notificationAccessGranted(): Boolean {
        return try {
            val flat = Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: ""
            flat.split(":").any { it.contains(packageName) }
        } catch (t: Throwable) {
            false
        }
    }

    private fun phoneStateGranted(): Boolean =
        checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED

    private fun screenersVisibleToSystem(): String {
        return try {
            val found = packageManager.queryIntentServices(Intent("android.telecom.CallScreeningService"), 0)
            if (found.isEmpty()) "none"
            else found.joinToString(", ") { it.serviceInfo.packageName + "/" + it.serviceInfo.name }
        } catch (t: Throwable) {
            "query failed: " + t.javaClass.simpleName
        }
    }

    private fun timeOf(epoch: Long): String = if (epoch <= 0L) "-" else CallLog.stamp(epoch)

    private fun updateLastEvent() {
        val t = CallLog.lastEventTime(this)
        if (t <= 0L) {
            lastEventText.text = "Last event: nothing recorded yet"
            return
        }
        val ageSec = (System.currentTimeMillis() - t) / 1000L
        val age = if (ageSec < 90) ageSec.toString() + "s ago" else (ageSec / 60L).toString() + "m ago"
        lastEventText.text = "Last event at " + CallLog.stamp(t) + "  (" + age + ")"
    }

    private fun refresh() {
        updateLastEvent()

        deviceText.text = "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")\n" +
            Build.MANUFACTURER + " " + Build.MODEL + "\nBuild " + Build.ID

        val hasRoleApi = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        var roleAvailable = false
        var roleHeld = false
        if (hasRoleApi) {
            val rm = getSystemService(RoleManager::class.java)
            roleAvailable = rm != null && rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)
            roleHeld = rm != null && rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
            roleText.text = "Offered by this device: " + yes(roleAvailable) + "\nHeld by this app now: " + yes(roleHeld) +
                "\nScreening services the system can see: " + screenersVisibleToSystem() +
                "\n\nIf the request dialog does not appear, set it by hand: Settings > Apps > Default apps > " +
                "Caller ID and spam app > Breakthrough Spike."
        } else {
            roleText.text = "Android 8 and 9 have no Call Screening role (it arrived in Android 10). " +
                "The app has to be picked as the caller ID and spam app in the Phone app settings instead. " +
                "Evidence that it was picked: a call appearing in the list below."
        }

        val notif = notificationAccessGranted()
        notifText.text = "Granted: " + yes(notif) +
            "\nNotifications seen by the listener: " + CallLog.notificationCount(this)

        val serviceCreated = CallLog.firstEventTime(this, "SERVICE  created")
        val serviceBound = CallLog.firstEventTime(this, "SERVICE  bound")
        val ringingSeen = CallLog.hasEvent(this, "RINGING")
        val watchSince = WatchService.startedAt
        pathText.text = "Screening service created: " + (if (serviceCreated > 0L) "yes at " + timeOf(serviceCreated) else "not once") +
            "\nScreening service bound: " + (if (serviceBound > 0L) "yes at " + timeOf(serviceBound) else "not once") +
            "\nWatch service running since: " + (if (watchSince > 0L) timeOf(watchSince) else "not running") +
            "\nPhone-state listener: " + (if (phoneStateGranted()) "allowed" else "not allowed (no READ_PHONE_STATE)") +
            "\nRinging seen by any path: " + yes(ringingSeen)

        val calls = CallLog.read(this)
        val withNumber = calls.count { it.number.trim().isNotEmpty() }
        val withoutNumber = calls.size - withNumber

        val verdict: String = when {
            !hasRoleApi && calls.isEmpty() ->
                "Nothing proven yet. Pick this app as the caller ID and spam app in the Phone settings, " +
                    "then call this phone from another number."
            !hasRoleApi && withNumber > 0 ->
                "Working on Android 8 or 9: the screening service fired and the number was readable."
            !hasRoleApi ->
                "The screening service fired but no number arrived. Numbers are being withheld by the carrier or the phone maker."
            !roleAvailable ->
                "This device does not offer the Call Screening role at all. The call half of Breakthrough is impossible here."
            !roleHeld ->
                "The role is available but not granted. Tap Request Call Screening role, allow it, " +
                    "then call this phone from another number."
            withNumber > 0 ->
                "Working. Role held, and " + withNumber + " incoming call(s) carried a readable number. " +
                    "A chosen contact can break through Do Not Disturb on this device."
            calls.isNotEmpty() ->
                "Role held and the service fired, but no call carried a number. The role is grantable but numbers " +
                    "are withheld, so VIP breakthrough would not work on this device."
            serviceBound > 0L ->
                "Role held, and the system has created and bound the screening service, but no call has reached it. " +
                    "Call this phone from another number, then press Refresh. If a real call still leaves this line " +
                    "unchanged, the role is held on paper but calls are not being routed to the service."
            else ->
                "Role held, but the system has never created the screening service. Nothing has reached the app yet. " +
                    "Call this phone from another number, then press Refresh. If that still does not create the " +
                    "service, the role is held on paper but the system is not binding it."
        }

        val sb = StringBuilder()
        if (hasRoleApi) {
            sb.append("Call Screening role offered: ").append(yes(roleAvailable)).append("\n")
            sb.append("Call Screening role held: ").append(yes(roleHeld)).append("\n")
        } else {
            sb.append("Call Screening role: not on this Android version, uses the caller ID and spam setting.\n")
        }
        sb.append("Screening service created: ").append(if (serviceCreated > 0L) "yes at " + timeOf(serviceCreated) else "not once").append("\n")
        sb.append("Screening service bound: ").append(if (serviceBound > 0L) "yes at " + timeOf(serviceBound) else "not once").append("\n")
        sb.append("Notification access: ").append(yes(notif)).append("\n")
        sb.append("Phone-state path: ").append(if (phoneStateGranted()) "allowed" else "not allowed").append("\n")
        sb.append("Ringing seen by any path: ").append(yes(ringingSeen)).append("\n")
        sb.append("Calls screened: ").append(calls.size)
        sb.append(" (").append(withNumber).append(" with a number, ").append(withoutNumber).append(" without)\n\n")
        sb.append(verdict)
        summaryText.text = sb.toString()

        callsText.text = if (calls.isEmpty()) {
            "Nothing yet."
        } else {
            val fmt = SimpleDateFormat("dd MMM HH:mm:ss", Locale.US)
            val out = StringBuilder()
            for (c in calls) {
                out.append(fmt.format(Date(c.time))).append("   ")
                out.append(if (c.number.trim().isEmpty()) "(no number)" else c.number).append("\n      ")
                out.append(c.direction).append(", presentation ").append(c.presentation).append("\n")
            }
            out.toString().trim()
        }

        rawText.text = if (CallLog.lastEventTime(this) <= 0L) "No events recorded yet." else CallLog.recentEvents(this, 14).joinToString("\n")
    }

    // ---------- actions ----------

    private fun askPermissions() {
        val want = ArrayList<String>()
        if (!phoneStateGranted()) want.add(Manifest.permission.READ_PHONE_STATE)
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            want.add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (want.isNotEmpty()) {
            try { requestPermissions(want.toTypedArray(), 3) } catch (t: Throwable) { }
        }
    }

    private fun startWatch() {
        try {
            val i = Intent(this, WatchService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(i) else startService(i)
        } catch (t: Throwable) {
            CallLog.event(this, "WATCH", "could not start: " + t.javaClass.simpleName + " " + t.message)
        }
    }

    private fun requestRole() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = getSystemService(RoleManager::class.java)
            if (rm == null || !rm.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                roleText.text = "This device does not offer the Call Screening role."
                return
            }
            if (rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)) {
                refresh()
                return
            }
            try {
                startActivityForResult(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING), 1)
            } catch (t: Throwable) {
                roleText.text = "Could not open the role dialog: " + t.javaClass.simpleName
            }
        } else {
            openDefaultApps()
        }
    }

    private fun openDefaultApps() {
        try {
            startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        } catch (t: Throwable) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun openNotificationAccess() {
        val i = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            startActivity(i)
        } catch (t: Throwable) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun copyLog() {
        try {
            val calls = CallLog.read(this)
            val out = StringBuilder()
            out.append("Breakthrough spike, Android ").append(Build.VERSION.RELEASE)
            out.append(" API ").append(Build.VERSION.SDK_INT).append(" ").append(Build.MANUFACTURER)
            out.append(" ").append(Build.MODEL).append("\n\n-- events --\n")
            out.append(CallLog.allEvents(this).joinToString("\n"))
            out.append("\n\n-- calls --\n")
            if (calls.isEmpty()) out.append("none")
            for (c in calls) {
                out.append(CallLog.stampMs(c.time)).append("  ")
                out.append(if (c.number.isEmpty()) "(no number)" else c.number).append("  ")
                out.append(c.direction).append("  ").append(c.presentation).append("\n")
            }
            val cm = getSystemService(ClipboardManager::class.java)
            cm?.setPrimaryClip(ClipData.newPlainText("breakthrough-log", out.toString()))
            CallLog.event(this, "APP", "log copied to clipboard")
            refresh()
        } catch (t: Throwable) {
            CallLog.event(this, "APP", "copy failed: " + t.javaClass.simpleName)
            refresh()
        }
    }

    private fun speak() {
        val t = tts
        if (t == null || !ttsReady) {
            speakPending = true
            return
        }
        t.speak(summaryText.text.toString(), TextToSpeech.QUEUE_FLUSH, null, "breakthrough-summary")
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        refresh()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // The phone-state listener is registered at watch-service start, so restart it once granted.
        if (requestCode == 3 && phoneStateGranted()) {
            try { startService(Intent(this, WatchService::class.java)) } catch (t: Throwable) { }
        }
        refresh()
    }
}
