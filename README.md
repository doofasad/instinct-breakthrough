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

It shows the device and API level, whether the Call Screening role is offered and whether this app holds it, whether notification access is granted, and a list of every call the screening service has seen, with the number and whether that number was allowed or withheld. One button requests the role, another opens notification access.

Install `spike/apk/BreakthroughSpike.apk`, grant the role, call the phone from another number, then read the verdict on screen. `spike/README.md` says what each outcome means.
