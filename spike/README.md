# Breakthrough spike

A throwaway app that answers one question on a real phone, before any of the product gets built:

**Can an app hold the Android Call Screening role and read the incoming number, so a chosen contact can break through Do Not Disturb?**

Everything else in Breakthrough depends on the answer. If the role can be held and the number read, the call half of the app is possible. If it cannot, the app is a notification manager and the VIP breakthrough feature is out of scope.

## What the app shows on launch

- The device: Android version, API level, manufacturer, model, build id.
- Call Screening role: whether the device offers it, and whether this app holds it right now.
- Notification access: granted or not, and how many notifications the listener has seen (the other half of the product).
- Buttons: request the Call Screening role, open notification access settings, open default apps settings, refresh, speak the summary, clear the call log.
- What the spike found: a plain-language verdict built from the facts above.
- Calls screened: every call the screening service has seen, newest first, with time, number, whether the number was allowed or withheld, and direction.

## How to test it

1. Install `BreakthroughSpike.apk` (allow install from unknown sources if asked; Play Protect may ask you to confirm).
2. Open the app. It shows the device and whether the role is offered.
3. Tap **Request Call Screening role** and allow it. If no dialog appears, use **Open default apps settings (fallback)** and set Breakthrough Spike as the caller ID and spam app.
4. Call the phone from another number. Let it ring, then hang up.
5. Open the app again, or tap **Refresh**. The call should be in the list with its number.

## What each outcome means

| What you see | What it means |
| --- | --- |
| Role held, call listed with a number | The call half works. VIP breakthrough, repeat-call breakthrough and the rest are all buildable. |
| Role held, call listed with "(no number)" | The role is grantable but numbers are withheld by the carrier or the phone maker. VIP breakthrough cannot work; the app would be notification-only. |
| Role offered but the request dialog never appears | The OEM blocks the role. Notification-only product. |
| "This device does not offer the Call Screening role at all" | Android reports no such role. Notification-only product. |
| Service never fires (role held, no calls listed) | The role is held but the system is not routing calls to the service. Worth a reboot and a retest before concluding anything. |

## Notes

- It records nothing outside the phone: one text file in the app's private storage. No network permission is declared at all.
- It never blocks a call. Every screened call is answered with the default "allow" response, so the phone rings as normal.
- The signing key (`keystore/spike-debug.jks`, password `breakthrough`) is a throwaway debug key. It is committed only so rebuilds install over the top of each other. It must never be used for anything on Play.

## Build

No Gradle. `./build.sh` with `SDK`, `BT`, `AJ`, `KOTLINC` pointing at build-tools 34, platform android-34 and a Kotlin 1.9 compiler.
