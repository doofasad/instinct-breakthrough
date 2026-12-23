package com.instinct.breakthrough.spike

import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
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
 * Breakthrough spike. Answers one question on a real phone:
 * can this app hold the Call Screening role and read the incoming number?
 *
 * Everything is displayed on one screen, in plain language, so the answer can be
 * read off the phone without a logcat cable.
 */
class MainActivity : Activity() {

    private lateinit var deviceText: TextView
    private lateinit var roleText: TextView
    private lateinit var notifText: TextView
    private lateinit var summaryText: TextView
    private lateinit var callsText: TextView

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speakPending = false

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
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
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

        root.addView(heading("This device"))
        deviceText = body(); root.addView(deviceText)

        root.addView(heading("Call Screening role"))
        roleText = body(); root.addView(roleText)

        root.addView(heading("Notification access"))
        notifText = body(); root.addView(notifText)

        root.addView(button("Request Call Screening role") { requestRole() })
        root.addView(button("Open notification access settings") { openNotificationAccess() })
        root.addView(button("Open default apps settings (fallback)") { openDefaultApps() })
        root.addView(button("Refresh") { refresh() })
        root.addView(button("Speak summary") { speak() })

        root.addView(heading("What the spike found"))
        summaryText = body(); root.addView(summaryText)

        root.addView(heading("Calls screened"))
        callsText = body(); root.addView(callsText)
        root.addView(button("Clear call log") {
            CallLog.clear(this)
            refresh()
        })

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

    private fun refresh() {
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
            calls.isEmpty() ->
                "Role held. No call has reached the app yet. Call this phone from another number, then press Refresh."
            withNumber > 0 ->
                "Working. Role held, and " + withNumber + " incoming call(s) carried a readable number. " +
                    "A chosen contact can break through Do Not Disturb on this device."
            else ->
                "Role held and the service fired, but no call carried a number. The role is grantable but numbers " +
                    "are withheld, so VIP breakthrough would not work on this device."
        }

        val sb = StringBuilder()
        if (hasRoleApi) {
            sb.append("Call Screening role offered: ").append(yes(roleAvailable)).append("\n")
            sb.append("Call Screening role held: ").append(yes(roleHeld)).append("\n")
        } else {
            sb.append("Call Screening role: not on this Android version, uses the caller ID and spam setting.\n")
        }
        sb.append("Notification access: ").append(yes(notif)).append("\n")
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
    }

    // ---------- actions ----------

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
            try {
                startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
            } catch (t: Throwable) {
                startActivity(Intent(Settings.ACTION_SETTINGS))
            }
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
}
