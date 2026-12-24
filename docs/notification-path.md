# The notification path

What this document decides: Breakthrough is built on notifications, not on call screening. Below is what an app can actually do on a current Android, what it cannot, what the user has to grant, and what is honestly left to sell. Each capability was checked against Android's current documentation, with the source linked at the claim. Where something has not been measured on a real phone, it says so.

## What the spike settled

On his Nothing A059 running Android 17 (API 37), the Call Screening role could be granted and was held, but the system never created or bound the screening service, so no call ever reached it. That path is finished as a foundation.

The same test showed the phone does tell apps about a call, through notifications. From the spike's event log on the night of 24 December:

- 00:14:48.536 the audio mode changed to RINGING, so a call was ringing.
- 00:14:49.016 the notification listener received a notification (count 1), 480 ms after the ring started.
- 00:14:49.062 a second one, 46 ms later.
- 00:15:06.979 a third one, about 18 seconds after that.

The log counted notifications. It did not record their package, title or text. That is the first thing the next build has to capture, because every rule in the product depends on what those three notifications actually contain.

## 1. What a notification listener can do

A `NotificationListenerService` is a service the system binds once the user turns on notification access. The system calls it when notifications are posted or removed and when their ranking changes, and it can ask for the list of notifications that are currently showing ([class documentation](https://developer.android.com/reference/android/service/notification/NotificationListenerService)).

From the notification object it gets the package that posted it, the id and tag, and the notification itself, including the title and text the app set ([EXTRA_TITLE](https://developer.android.com/reference/android/app/Notification#EXTRA_TITLE), [EXTRA_TEXT](https://developer.android.com/reference/android/app/Notification#EXTRA_TEXT)). It also gets the notification's category, so an incoming call is recognisable as one ([CATEGORY_CALL](https://developer.android.com/reference/android/app/Notification#CATEGORY_CALL)).

It can dismiss another app's notification: `cancelNotification` takes the notification's key and "inform[s] the notification manager about dismissal" ([cancelNotification](https://developer.android.com/reference/android/service/notification/NotificationListenerService#cancelNotification(java.lang.String))).

Where it cannot be relied on:

- The content is whatever the posting app chose to put in the notification. If an app posts "3 new messages" with no names, there is nothing to classify.
- It only sees what arrives while it is connected. Notifications posted while it is not running are missed, and on reconnect the most it can do is list what is still showing ([getActiveNotifications](https://developer.android.com/reference/android/service/notification/NotificationListenerService#getActiveNotifications())).
- It cannot get access or be bound at all on low-RAM devices running Android Q or below, and the system ignores a listener running in a work profile (class documentation, above).
- Every operation has to wait for the `onListenerConnected` callback. Before that, only `requestRebind` is safe (class documentation, above).
- Dismissing is not controlling. The app that posted the notification can post it again, and removing a call notification does not end the call.

In short: a dependable way to see that something happened, and a weak way to change what the phone is doing.

## 2. Silencing a call that is already ringing

Two levers exist. Both are narrower than they look.

**DND access.** An app can ask whether it holds notification policy access, and the user grants it on a settings screen the app sends them to ([isNotificationPolicyAccessGranted](https://developer.android.com/reference/android/app/NotificationManager#isNotificationPolicyAccessGranted())).

But an app targeting Android 15 or higher cannot change the global DND state or policy. Calls to `setInterruptionFilter` and `setNotificationPolicy` now create or update an automatic rule owned by the app, and the system merges it with everything else under "most restrictive wins" ([Android 15 behaviour changes](https://developer.android.com/about/versions/15/behavior-changes-15), [setInterruptionFilter](https://developer.android.com/reference/android/app/NotificationManager#setInterruptionFilter(int))). The app can add silence. It cannot turn DND off, and it cannot let something through that the user's own settings block.

**Ringer mode.** `setRingerMode` is the direct lever for making the phone quiet, and it has the same gate: from Android N onward, a ringer mode change that would toggle DND is refused unless the app holds notification policy access ([setRingerMode](https://developer.android.com/reference/android/media/AudioManager#setRingerMode(int))).

**The timing problem, honestly.** The app learns about a call about half a second after the phone starts ringing, measured on his phone. Add the time to classify the caller and make the call, and the first second or so of the ring will be audible. On a slow phone, or when the listener's process has been idle, it will be worse.

There is also a gap in what the documentation promises. Android documents that the ringer mode changes. It does not document that a call which is already ringing goes quiet when it does. In practice it should, because the ringtone plays on the ringer stream that the mode controls, but that is an inference rather than a promise, and it has to be measured on his phone before anything is built on it.

What the app cannot do at all: answer, decline or end a cellular call. Those belong to the default phone app and to call screening, the role that does not bind on his phone.

## 3. Do we get the caller's number?

For a normal SIM call the notification is written by the phone app, and what it puts in it is the phone app's choice. The common pattern is the contact's name when the phone recognises the number, and the number itself when it does not. That varies by phone maker and has not been measured on his device. Since one call produced three notifications, some of them may carry the number and some may not.

The platform's documented way to get the number is the phone state broadcast, which carries the incoming number only for receivers that hold both `READ_CALL_LOG` and `READ_PHONE_STATE`. That API is deprecated, and the documentation points to the call screening and in-call service APIs instead ([ACTION_PHONE_STATE_CHANGED](https://developer.android.com/reference/android/telephony/TelephonyManager#ACTION_PHONE_STATE_CHANGED), [EXTRA_INCOMING_NUMBER](https://developer.android.com/reference/android/telephony/TelephonyManager#EXTRA_INCOMING_NUMBER)).

That matters commercially. Play only allows the Call Log permission group for apps that are the default phone handler ([Play sensitive permissions](https://support.google.com/googleplay/android-developer/answer/16558241)). Reading the number from the platform would mean becoming a phone app, which we are not going to do.

The consequence for the product: any rule that keys on a number is only as good as the text in the notification. Rules that key on a contact name are more likely to work, but two contacts with the same name collide. After the call, a "who tried to reach me" record can only contain what the notification said.

## 4. WhatsApp, Telegram and Signal

These apps ring through their own notifications, not through the phone app, so call screening never covered them either.

Since Android 12 the recommended shape for a call notification is `CallStyle`: the caller as a person, and answer and decline buttons that are pending intents held by the system. The documentation notes that handing another app a pending intent gives that app permission to perform the action ([CallStyle](https://developer.android.com/develop/ui/views/notifications/call-style)).

What we can rely on: the notification exists, it comes from a known package, it carries a display name, and it can be counted and logged.

What is not established, and has to be measured on the phone:

- The exact title and text wording, which changes between app versions and languages.
- Whether a phone number appears at all. Usually it does not, because these apps match the caller against your own address book and show a name.
- Whether dismissing the notification stops the ring. It stops the notification. The call keeps ringing inside the app, and the caller keeps hearing it ring.
- Whether firing the notification's decline button works from a listener. The pending intent is in the notification and the documentation says possession of it grants the action, but this is not a supported integration path, and the app may check who is calling it.

The one place native DND may leave a gap: the People filter is documented in terms of calls, messages and conversations ([Android Help: Do Not Disturb](https://support.google.com/android/answer/9069335)). Whether a WhatsApp or Telegram call notification counts as a call for that filter is not documented and has not been tested. If it does not, cross-app calls are the only interruption the phone genuinely cannot handle today, and that is a real reason for this app to exist.

## 5. What the user has to grant, and what Play says

**Notification access.** The user turns it on in settings; there is no permission prompt (class documentation, above). Play's sensitive permissions policy lists the permissions that need a declaration form, and notification access is not among them. That list covers SMS and call log, location, package visibility, accessibility, install packages, body sensors, Health Connect, VPN, exact alarms, full-screen intents and age signals ([Play sensitive permissions](https://support.google.com/googleplay/android-developer/answer/16558241)). It still falls under the general rule that a permission must be necessary for the advertised core function, and notification content is user data. On Android 13 and up, some device settings can be locked for an app until the user allows restricted settings for it ([Android Help: restricted settings](https://support.google.com/android/answer/12623953)).

**DND (notification policy) access.** Another settings toggle. Needed for ringer mode changes that touch DND, and for a notification channel that can interrupt during DND, which the documentation allows for apps holding policy access as long as the user has not changed the channel since it was created ([setBypassDnd](https://developer.android.com/reference/android/app/NotificationChannel#setBypassDnd(boolean))).

**Call log and phone state.** Needed only if we want the number from the platform, and Play requires the app to be the default phone handler for call log. Not a bar we should try to clear.

**Call screening role.** Dead on his phone, and a hand review on Play even where it works ([ROLE_CALL_SCREENING](https://developer.android.com/reference/android/app/role/RoleManager#ROLE_CALL_SCREENING)).

**Foreground service.** The spike needed one to stay alive. Android requires the service type to be declared, and Play reviews some types. The listener itself is bound by the system; this is about keeping the app's own process alive.

One date to write down: from 31 August 2026, new apps and updates on Play must target Android 16 (API level 36) or higher ([Play target API](https://support.google.com/googleplay/android-developer/answer/11926878)). That means the Android 15 DND restriction in section 2 applies to us from the first release. We also checked the Android 17 targeting behaviour changes and found nothing there that touches notification listeners or DND ([Android 17 behaviour changes](https://developer.android.com/about/versions/17/behavior-changes-17)).

## 6. How this breaks in the field

**Listener not connected.** The most common complaint for every app of this kind. If the process is killed or the listener unbound, calls are missed silently. His own test needed a foreground service to stay alive through the call.

**Battery savers.** Doze defers background work, and several phone makers go further and kill background processes ([Doze and App Standby](https://developer.android.com/training/monitoring-device-state/doze-standby)). The only lever is asking the user to exempt the app from battery optimisation, which users dislike and which Play accepts only for narrow cases.

**The first ring.** Measured at about half a second, before any decision is made. The app cannot make the phone silent before the ringtone starts, so the promise has to be "we cut it short", not "we stop it".

**Duplicates.** One call produced three notifications. Without deduplication by package, caller and a short time window, a VIP gets two alerts and the digest counts one call twice.

**Wording changes.** Rules that match text break silently when WhatsApp or Telegram changes a word. Matching should use structured signals first, meaning package, category and person, and text last. Every decision should record why it fired, so a support question has an answer.

**Permission revoked.** A user can turn notification access off at any time. The app has to notice and say so instead of going quiet.

**Incomplete records.** If the app is killed during DND, the digest is incomplete and should say so rather than imply a quiet night.

## 7. What is honestly left to sell

Native Android already does two of the things the original pitch promised. DND's People filter lets calls from starred contacts through, and "allow repeat callers" lets a second call from the same number ring within 15 minutes ([Android Help: Do Not Disturb](https://support.google.com/android/answer/9069335)). VIP calls breaking through DND is not a feature we can sell.

What the phone still does not do, ranked by whether someone would pay 149 rupees for it:

1. **Per-contact and per-app rules with time windows.** One People list and one repeat-caller rule is the whole of native DND. It cannot say "my mother rings through after 10pm but only twice", or "no Slack between 9 and 7 except from my manager". This is the strongest case. The gap is real, it is what people mean when they say DND is too blunt, and the app's rules sit on top of DND rather than pretending to replace it.
2. **A digest of what was silenced.** The phone keeps silenced notifications, and Android's notification history shows dismissed and recent ones, so a raw list already exists. That history has to be switched on, some phones do not have it, and it holds one day. It is a list rather than a recap: who tried, how often, and what a call turned into, in one place at a time you choose ([Android Help: notification history](https://support.google.com/android/answer/9079661)). Worth paying for if the recap is genuinely better than scrolling the shade.
3. **A log of who tried to reach you**, across cellular calls, WhatsApp, Telegram and Signal in one list. Useful, but it competes with the phone's own call log plus notification history ([Android Help: notification history](https://support.google.com/android/answer/9079661)), so it only sells as part of the digest.
4. **Auto-reply to non-VIPs.** The weakest. The reply goes out as the user, there is no API for sending a WhatsApp or Telegram message, so the only route is the reply action the chat app itself puts on its notification ([RemoteInput](https://developer.android.com/reference/android/app/RemoteInput)), and a wrong automatic reply costs the user a relationship. I would not put this in a paid product.

The decision he has to make: whether a rules-plus-digest app is worth building at 149 rupees when the phone already does the headline feature, knowing it rests on a permission the user can revoke, a background process that some phones kill, and notification text that other apps can change without telling us.
