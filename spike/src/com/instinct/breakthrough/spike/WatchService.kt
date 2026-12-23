package com.instinct.breakthrough.spike

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.pm.PackageManager
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager

/**
 * An independent second path: does this phone tell apps that a call is happening at all?
 *
 * Two signals, both logged as they change:
 *   PHONE  - the telephony call state (RINGING / OFFHOOK / IDLE), needs READ_PHONE_STATE
 *   AUDIO  - the audio mode (ringing / in call), needs no permission at all
 *
 * It runs as a foreground service so the process is still alive when the phone is locked
 * and a call comes in, which is the case that matters.
 */
class WatchService : Service() {

    companion object {
        @Volatile var startedAt: Long = 0L
    }

    private val handler = Handler(Looper.getMainLooper())
    private var lastMode = -1
    private var phoneListener: PhoneStateListener? = null

    override fun onCreate() {
        super.onCreate()
        startedAt = System.currentTimeMillis()
        startForegroundSafely()
        CallLog.event(this, "WATCH", "foreground watch service created")
        registerPhoneState()
        handler.postDelayed(poll, 500)
    }

    private fun startForegroundSafely() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = getSystemService(NotificationManager::class.java)
                if (nm != null && nm.getNotificationChannel("watch") == null) {
                    val ch = NotificationChannel("watch", "Call watch", NotificationManager.IMPORTANCE_LOW)
                    ch.setShowBadge(false)
                    nm.createNotificationChannel(ch)
                }
            }
            val n: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(this, "watch")
                    .setContentTitle("Breakthrough spike is watching")
                    .setContentText("Logging calls so the test can be read afterwards")
                    .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                    .setOngoing(true)
                    .build()
            } else {
                Notification.Builder(this)
                    .setContentTitle("Breakthrough spike is watching")
                    .setContentText("Logging calls so the test can be read afterwards")
                    .setSmallIcon(android.R.drawable.stat_sys_phone_call)
                    .setOngoing(true)
                    .build()
            }
            startForeground(1, n)
        } catch (t: Throwable) {
            CallLog.event(this, "WATCH", "startForeground failed: " + t.javaClass.simpleName + " " + t.message)
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            try {
                val am = getSystemService(AudioManager::class.java)
                val mode = am?.mode ?: -1
                if (mode != lastMode) {
                    CallLog.event(this@WatchService, "AUDIO", "mode " + modeName(mode))
                    lastMode = mode
                }
            } catch (t: Throwable) {
                CallLog.event(this@WatchService, "AUDIO", "poll failed " + t.javaClass.simpleName)
            }
            handler.postDelayed(this, 1000)
        }
    }

    private fun modeName(mode: Int): String = when (mode) {
        AudioManager.MODE_NORMAL -> "normal"
        AudioManager.MODE_RINGTONE -> "RINGING"
        AudioManager.MODE_IN_CALL -> "in call"
        AudioManager.MODE_IN_COMMUNICATION -> "in communication"
        else -> "code " + mode
    }

    @Suppress("DEPRECATION")
    private fun registerPhoneState() {
        if (checkSelfPermission(Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) {
            CallLog.event(this, "PHONE", "not registered: READ_PHONE_STATE not granted")
            return
        }
        try {
            val tm = getSystemService(TelephonyManager::class.java)
            val listener = object : PhoneStateListener() {
                override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                    CallLog.event(this@WatchService, "PHONE", "state " + stateName(state) + " number " + (if (phoneNumber.isNullOrEmpty()) "-" else phoneNumber))
                }
            }
            phoneListener = listener
            tm?.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
            CallLog.event(this, "PHONE", "listener registered")
        } catch (t: Throwable) {
            CallLog.event(this, "PHONE", "listener failed: " + t.javaClass.simpleName + " " + t.message)
        }
    }

    private fun stateName(state: Int): String = when (state) {
        TelephonyManager.CALL_STATE_IDLE -> "IDLE"
        TelephonyManager.CALL_STATE_RINGING -> "RINGING"
        TelephonyManager.CALL_STATE_OFFHOOK -> "OFFHOOK"
        else -> "code " + state
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        CallLog.event(this, "WATCH", "onStartCommand")
        return START_STICKY
    }

    override fun onDestroy() {
        CallLog.event(this, "WATCH", "watch service destroyed")
        startedAt = 0L
        handler.removeCallbacksAndMessages(null)
        try {
            @Suppress("DEPRECATION")
            phoneListener?.let { l ->
                getSystemService(TelephonyManager::class.java)?.listen(l, PhoneStateListener.LISTEN_NONE)
            }
        } catch (t: Throwable) { }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
