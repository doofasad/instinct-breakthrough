package com.instinct.breakthrough.spike

import android.content.Intent
import android.os.IBinder
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager

/**
 * The whole point of the spike. Three separate facts get logged, because they fail separately:
 *
 *   SERVICE created   - the system actually instantiated us
 *   SERVICE bound     - the system bound to us as the screening service
 *   CALL ...          - a call reached onScreenCall, and whether it carried a number
 *
 * A service that is never created is a different problem from one that is created and sees no calls.
 *
 * Every screened call is answered with the default "allow" response, so calls ring exactly as normal.
 */
class ScreeningService : CallScreeningService() {

    override fun onCreate() {
        super.onCreate()
        CallLog.event(this, "SERVICE", "created")
    }

    override fun onBind(intent: Intent?): IBinder? {
        CallLog.event(this, "SERVICE", "bound action=" + (intent?.action ?: "none"))
        return super.onBind(intent)
    }

    override fun onUnbind(intent: Intent?): Boolean {
        CallLog.event(this, "SERVICE", "unbound")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        CallLog.event(this, "SERVICE", "destroyed")
        super.onDestroy()
    }

    override fun onScreenCall(callDetails: Call.Details) {
        try {
            val handle = callDetails.handle
            val number = handle?.schemeSpecificPart ?: ""
            val presentation = when {
                handle == null -> "no handle at all"
                callDetails.handlePresentation == TelecomManager.PRESENTATION_ALLOWED -> "allowed"
                callDetails.handlePresentation == TelecomManager.PRESENTATION_RESTRICTED -> "restricted"
                callDetails.handlePresentation == TelecomManager.PRESENTATION_UNKNOWN -> "unknown"
                else -> "code " + callDetails.handlePresentation
            }
            val direction = if (callDetails.callDirection == Call.Details.DIRECTION_INCOMING) "incoming"
            else "direction " + callDetails.callDirection
            CallLog.add(this, CallLog.Entry(System.currentTimeMillis(), number, presentation, direction))
            CallLog.event(this, "CALL", "screened " + (if (number.isEmpty()) "(no number)" else number) + " presentation " + presentation)
        } catch (t: Throwable) {
            CallLog.add(this, CallLog.Entry(System.currentTimeMillis(), "", "error " + t.javaClass.simpleName, "incoming"))
            CallLog.event(this, "CALL", "error " + t.javaClass.simpleName + " " + t.message)
        } finally {
            // Never block anything: this is a test tool, all calls must ring as normal.
            respondToCall(callDetails, CallResponse.Builder().build())
        }
    }
}
