# Breakthrough spike

A throwaway app that answers one question on a real phone, before any of the product gets built:

**Can an app hold the Android Call Screening role and read the incoming number, so a chosen contact can break through Do Not Disturb?**

Everything else in Breakthrough depends on the answer. If the role can be held and the number read, the call half of the app is possible. If it cannot, the app is a notification manager and the VIP breakthrough feature is out of scope.

## What the app shows on launch

- A prominent **last event at HH:mm:ss (Ns ago)** line. The age keeps ticking every second, so a screen that has stopped updating is obvious at a glance.
- The device: Android version, API level, manufacturer, model, build id.
- Call Screening role: whether the device offers it, whether this app holds it right now, and which screening services the system can see (that is the manifest being read back by the phone).
- Notification access: granted or not, and how many notifications the listener has seen.
- The second path: when the screening service was created, when it was bound, since when the watch service has been running, whether the phone-state listener is allowed, and whether any path has seen the phone ring.
- Buttons: request the Call Screening role, open notification access settings, open default apps settings, refresh, speak the summary, copy the log to the clipboard.
- What the spike found: a plain-language verdict built from all of the above.
- Calls screened: every call the screening service has seen, newest first, with time, number, whether the number was allowed or withheld, and direction.
- Raw log: the last 14 entries of the event file, as written, monospaced.

While the screen is open it re-reads the log once a second, so a call that arrives while you are watching appears without pressing anything.

## Build 2: what changed and why

Build 1 could only say "no calls logged", which is the same screen for three completely different failures. Build 2 separates them.

| What build 2 adds | The question it answers |
| --- | --- |
| `SERVICE created` and `SERVICE bound` are logged from `onCreate`/`onBind` of the screening service, with timestamps, and shown as "Screening service created: yes at HH:mm:ss" / "bound: yes at HH:mm:ss" | Is the service being bound at all? A service that is never created is a different problem from one that is created and sees nothing. |
| Every event is appended to `events.log` in the app's private storage as it happens, and the last 14 lines are shown on screen | What actually happened, in order, without a logcat cable or a refresh. |
| A bold "last event at HH:mm:ss (Ns ago)" line, re-ticking every second | Is what I am reading current, or is the screen stale? |
| `WatchService`, a foreground service that logs the telephony call state (RINGING/OFFHOOK/IDLE) and the audio mode (ringing/in call) as they change | Does this phone tell apps that a call is happening at all? The audio mode needs no permission, so this path works even if the phone-state permission is refused. |
| "Screening services the system can see" from `queryIntentServices` | Is the manifest's screening component visible and registered to the system? |
| "Copy log to clipboard" | The whole event log can be pasted somewhere instead of photographed. |
| The screen re-reads the log every second while it is open | A call that arrives while the app is in front of you shows up live, with no refresh. |

Nothing in build 1 was removed. The wording of the existing sections is unchanged.

## What each line proves

- **Last event at ...** moving while you watch: the app is alive and writing. Frozen: the screen is stale, press Refresh.
- **Screening service created: yes at ...**: the system instantiated the screening service at least once. If this is "not once" after a real call, the role is held on paper but nothing is binding the service.
- **Screening service bound: yes at ...**: Telecom bound to the service, which is the step that has to happen before any call can be screened.
- **Watch service running since ...**: the process is being kept alive deliberately, so a missing event is not just the app being killed.
- **Phone-state listener: allowed / not allowed**: whether the READ_PHONE_STATE permission was granted.
- **Ringing seen by any path: yes**: the phone reported a ringing call through the telephony state or the audio mode. This is independent of call screening entirely, so "yes" here with no screened call means the phone reports calls but does not route them to the screening service.
- **Calls screened, with a number**: the role works and numbers are readable. The feature is buildable.
- **Calls screened, "(no number)"**: the role works but the number is withheld. VIP breakthrough cannot work.
- **Raw log lines**: `SERVICE`, `CALL`, `PHONE`, `AUDIO`, `WATCH`, `NOTIF`, `APP`, each with a millisecond timestamp.

## How to test it

1. Install `apk/BreakthroughSpike-v2.apk` (allow install from unknown sources if asked; Play Protect may ask you to confirm).
2. Open the app. Allow the phone-state permission when asked. It shows the device and whether the role is offered.
3. Tap **Request Call Screening role** and allow it. If no dialog appears, use **Open default apps settings (fallback)** and set Breakthrough Spike as the caller ID and spam app.
4. Note the time on the **Last event** line, then leave the app (do not force stop it).
5. Call the phone from another number. Let it ring twice, hang up.
6. Open the app again. The call should be in the list with its number, and the second-path section should say the phone was seen ringing.

## What each outcome means

| What you see | What it means |
| --- | --- |
| Role held, call listed with a number | The call half works. VIP breakthrough, repeat-call breakthrough and the rest are all buildable. |
| Role held, call listed with "(no number)" | The role is grantable but numbers are withheld by the carrier or the phone maker. VIP breakthrough cannot work; the app would be notification-only. |
| Role held, service created and bound, no call listed after a real call | Telecom binds the service but does not hand it calls. Worth one reboot and retest; if it repeats, the OEM's call path is the problem. |
| Role held, service never created | The system is not binding the service at all. The role is held on paper only. |
| Role offered but the request dialog never appears | The OEM blocks the role. Notification-only product. |
| "This device does not offer the Call Screening role at all" | Android reports no such role. Notification-only product. |

## Manifest, checked against the current requirements

The screening service is declared exactly as the current Android documentation requires:

- `android:exported="true"` (required for any component with an intent filter once an app targets Android 12 or higher)
- `android:permission="android.permission.BIND_SCREENING_SERVICE"`
- an intent filter for `android.telecom.CallScreeningService`

Android 17 (API 37) lists no telecom or call-screening change in its behaviour-change notes, and the `android.telecom` API diff from 36 to 37 leaves `CallScreeningService` untouched (37.1 to 37.2 only adds `CallResponse.isRejectedAsMissed()`). Nothing in API 37 stops the service being bound.

The framework binds to the app the user has chosen for `ROLE_CALL_SCREENING` when a call arrives, before the phone rings, and the app must call `respondToCall` within five seconds of being bound. This app always answers "allow", so calls ring exactly as normal: it is a recorder, not a blocker.

## Permissions

- `READ_PHONE_STATE`: only for the telephony call state on the second path. Refusing it still leaves the audio-mode path working.
- `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `POST_NOTIFICATIONS`: for the watch service that keeps the process alive while the phone is locked.
- No network permission is declared at all. Nothing leaves the phone.

## Notes

- Everything is stored in two text files in the app's private storage. The whole log can be copied to the clipboard from the app.
- The watch service polls the audio mode once a second while it runs. That is fine for a diagnostic build and would not ship in the product.
- The signing key (`keystore/spike-debug.jks`, password `breakthrough`) is a throwaway debug key, committed only so rebuilds install over the top of each other. It must never be used for anything on Play.

## Build

No Gradle. `./build.sh` with `SDK`, `BT`, `AJ`, `KOTLINC` pointing at build-tools 34, platform android-34 and a Kotlin 1.9 compiler.
