package com.instinct.breakthrough.spike

import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.TelecomManager

/**
 * The whole point of the spike. If this service is called when a call comes in,
 * the app holds the Call Screening role. If the handle carries a number, a chosen
 * contact can break through Do Not Disturb. If the handle is null or restricted,
 * the role is grantable but the number is not readable, which kills the VIP feature.
 *
 * Every screened call is logged, including the case where no number arrives.
 */
class ScreeningService : CallScreeningService() {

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
        } catch (t: Throwable) {
            CallLog.add(this, CallLog.Entry(System.currentTimeMillis(), "", "error " + t.javaClass.simpleName, "incoming"))
        } finally {
            // Never block anything: this is a test tool, all calls must ring as normal.
            respondToCall(callDetails, CallResponse.Builder().build())
        }
    }
}
