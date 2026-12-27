# Play Console: Data safety answers

Answers for the Play Console "Data safety" form, one section per app. Reviewed against the Firestore schema
(`docs/IMPLEMENTATION_PLAN.md` section 7) and the SDKs the apps include (Firebase Auth, Cloud Firestore, Cloud
Messaging, App Check with Play Integrity). Public policy: https://vesper.dculus.com/privacy (`web/src/pages/privacy.astro`).
**Release gate:** several features described here (sign-in, linking, usage sync, web
deletion) land in later milestones. Before the first public release, verify each row against the shipped code and
remove anything not shipped. Re-check this file whenever a Firebase SDK or a Firestore field is added.

Common to both apps
- Data is encrypted in transit: **Yes** (TLS to Firebase).
- Users can request deletion: **Yes**, in the app (Profile, Delete account and all data) and at the web deletion page
  (https://vesper.dculus.com/delete-account).
- Data shared with third parties: **No**. Firebase/Google acts as a processor, which Play does not count as sharing.
- Ads / ad SDKs: **None**. No Crashlytics, no advertising ID (its permission is removed from the manifest). Vesper
  includes Firebase Analytics, off until the person opts in; Vesper Kids does not include it.
- Data is not used for ads, marketing or profiling. Purposes: **App functionality**, plus **Account management** for
  sign-in data, plus **Analytics** for Vesper's opt-in anonymous stats (`docs/ANALYTICS.md`). Vesper Kids sends no
  analytics.
- Independent security review: No.

## Vesper (parent / main app)

**Form status:** Crash logs and Diagnostics were added to the Vesper form and saved on 2026-12-27; the next release
upload sends them for review. The release with crash reports must not reach production before that review passes.

Collection is optional. With no account and stats off, no usage data leaves the device, only:
- one anonymous "said no" count when the person declines stats;
- the minimum-version check (both apps): a Firestore read of `appConfig/{applicationId}` with an App Check token (Play
  Integrity). It carries no user data; Google sees what any request carries, such as the IP address and the Firebase
  user agent (device model, OS and SDK versions).

Push registration is off until a parent signs in (`firebase_messaging_auto_init_enabled` is `false` in both apps).

QR scanner (Vesper only, when a parent scans a link code): Google's ML Kit reads the code on the phone, and images are
not sent. The library sends Google device and app information, device or per-installation identifiers, and performance
and usage data ([disclosure](https://developers.google.com/ml-kit/android-data-disclosure)), encrypted and not passed
to third parties. The Diagnostics and Device or other IDs rows cover it.

| Play category | Data type | Collected | Shared | Optional | Purpose |
|---|---|---|---|---|---|
| Personal info | Email address | Yes | No | Yes (account) | Account management, App functionality |
| Personal info | Name (display name) | Yes | No | Yes (account) | Account management |
| Personal info | User IDs (Firebase uid) | Yes | No | Yes | Account management, App functionality |
| Device or other IDs | FCM token, Firebase installation ID | Yes | No | Yes | App functionality |
| App activity | Other actions (blocks, limits, schedules set while signed in and linked) | Yes | No | Yes | App functionality |
| App activity | App interactions (opt-in stats: screens and features used, daily screen time and unlocks, rounded) | Yes | No | Yes (asked on first start) | Analytics |
| App activity | Installed apps (opt-in stats: packages of apps put in a block, top 5 used / blocked apps per day; to our own server only, never to Google) | Yes | No | Yes | Analytics |
| Device or other IDs | Random install ID and Google Analytics app instance ID for opt-in stats (not the account or advertising ID). Separately, whatever the stats choice: ML Kit identifiers when a parent uses the QR scanner | Yes | No | Yes | Analytics |
| App info and performance | Crash logs (opt-in: exception class names and our own stack frames, no messages; to our own server only) | Yes | No | Yes | Analytics |
| App info and performance | Diagnostics: ANRs and low-memory kills (stats opt-in, to our own server only). Separately, whatever the stats choice: ML Kit performance and usage data when a parent uses the QR scanner | Yes | No | Yes | Analytics |
| Location | Approximate location (country and city estimated from the IP address by our self-hosted OpenPanel and Google Analytics; the IP is not stored) | Yes | No | Yes | Analytics |

Not collected: precise location, contacts, messages, photos/videos, audio, files, calendar, health, financial info, web
browsing history, the full list of apps installed on the parent phone (only the packages
named above).

Blocking log: the app keeps a local diagnostics log (foreground apps and block decisions, capped at about 1 MB) in
every build. The app never transmits it; the person can only send it themselves through the Android share sheet
(Profile, Share blocking log). Data that stays on the device, or that the user sends through a user-initiated share
they choose, is not "collected" in Play's sense, so it is not declared. Revisit this if the log is ever uploaded by
the app.

## Vesper Kids (child app)

The child app only works linked to a parent. The data below goes to the linked parent's account.

| Play category | Data type | Collected | Shared | Optional | Purpose |
|---|---|---|---|---|---|
| App activity | App interactions (foreground app, daily per-app minutes and opens) | Yes | No | No | App functionality |
| App activity | Installed apps (launchable apps list: package and label) | Yes | No | No | App functionality |
| Device or other IDs | Firebase installation ID (and the identifiers Firebase SDKs create), link code | Yes | No | No | App functionality |
| Device or other IDs | Device model and name | Yes | No | No | App functionality |
| App activity | Other actions (battery level, charging state, Android version, supported feature version, time zone offset, online/last-seen time, requests for more time, permission-lost alerts; Play has no "device info" category) | Yes | No | No | App functionality |
| Personal info | User IDs (child uid) | Yes | No | No | App functionality |

Blocking log: same as the phone app. Vesper Kids keeps the local log in every build and never transmits it (not even
to the linked parent); it only leaves the phone through a user-initiated share (Home, Share blocking log). Not declared.

Play In-App Review (Vesper only, not Vesper Kids): Vesper sometimes asks Google Play to show its own rating card.
Google's [data disclosure for the library](https://developer.android.com/guide/playcore/in-app-review#data-safety)
lists the rating and review text the person types. They type it into Play's card, choose to submit it, and it goes to
Google Play, not to Vesper: the app cannot read it, or even tell whether the card was shown. No form row is added for
it. The time and number of requests are stored on the phone only.

Neither app has an AI feature or SDK (`verifyManifests` fails if the Firebase AI SDK gets in).

Notes
- The installed-apps list is declared; the app must not use `QUERY_ALL_PACKAGES` (launcher-intent query only).
- Usage Access and Accessibility are declared separately in the permissions declaration forms (other M10 stories).
- Families Policy: the child app is parent-installed, with no ads and no third-party SDKs beyond Firebase. Confirm the
  target-audience answers before submission.
