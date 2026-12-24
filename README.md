# Breakthrough

An Android app that fixes Do Not Disturb: important calls and messages still get through, and everything else waits for a quiet digest instead of being lost.

The core idea: Android's DND is all or nothing. Breakthrough lets a chosen few contacts, a second call from the same number, and notifications containing words you care about break through, while everything else is held and delivered as one clean summary at a time you choose.

## Status

Planning. The app is not built yet. The first step is a technical spike, because the whole design depends on one Android constraint.

## The constraint that decides the design

Letting a chosen contact ring through DND means knowing who is calling. Android only gives that to an app holding the Call Screening role, which Google reviews by hand and can refuse. Everything else in the app (the notification digest, keyword rules, schedules) needs only notification access, which the user grants with no review.

So the build order is:

1. Spike: request the Call Screening role on a real phone and confirm an incoming number can be read.
2. Notification side: capture, keyword rules, schedule and calendar triggers, digest, and a log of what broke through and why.
3. Call side, only if the spike passes: VIP numbers, repeat calls, and the DND interaction.
4. Play Store submission, including the Call Screening declaration.

## Planned stack

Kotlin, Jetpack Compose, Room, WorkManager. Offline, no account, no server, nothing leaves the phone.

## Licence

Not decided yet.


---

## Spike

The first step of the plan above, built: `spike/` is a throwaway app that answers the one question everything else depends on, on a real phone.

Build 2 is the diagnostic build. It logs the moment the screening service is created and bound, writes every event to a plain text file as it happens, keeps a foreground watch service that independently sees the phone ring, and shows the last event time ticking on screen so a stale screen cannot be mistaken for a failure.

Install `spike/apk/BreakthroughSpike-v2.apk`, grant the role, call the phone from another number, then read the verdict on screen. `spike/README.md` says what each line proves and what each outcome means.

---

## Notification path

`docs/notification-path.md` is the technical case for building on notifications instead of call screening. It covers what a notification listener can see and do, why DND access can no longer turn DND off on a current Android, why the caller's number is the weak point, what WhatsApp, Telegram and Signal give us, the grants and the Play rules, the ways it will fail in the field, and what is honestly left to sell.

It also records the timing from the spike log: the listener saw the first notification 480 ms after the call started ringing, and one call produced three notifications.
