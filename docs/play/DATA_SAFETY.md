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
- Ads / ad SDKs: **None**. No Firebase Analytics, no Crashlytics, no advertising ID.
- Data is not used for ads, marketing or profiling. Purposes: **App functionality**, plus **Account management** for
  sign-in data, plus **Analytics** for Vesper's opt-in anonymous stats (`docs/ANALYTICS.md`). Vesper Kids sends no
  analytics.
- Independent security review: No.

## Vesper (main app: parent phone, or child phone in child mode)

Since the child phone moved into Vesper (role picker, 13+), the same app can also run as a child's phone. In that mode it
sends what the Vesper Kids table below lists to the linked parent, sends no analytics, and keeps the persistent
"Managed by" notice. The rows below already cover those types; "App functionality" was added to App interactions and
Installed apps (Play Console, 2026-12-20). The other child-mode types (device IDs, other actions, user IDs) were declared
already for the parent features.

Collection is optional: with no account and stats off, nothing leaves the device (except one anonymous "said no"
count when the person declines stats).

| Play category | Data type | Collected | Shared | Optional | Purpose |
|---|---|---|---|---|---|
| Personal info | Email address | Yes | No | Yes (account) | Account management, App functionality |
| Personal info | Name (display name) | Yes | No | Yes (account) | Account management |
| Personal info | User IDs (Firebase uid) | Yes | No | Yes | Account management, App functionality |
| Device or other IDs | FCM token, Firebase installation ID | Yes | No | Yes | App functionality |
| App activity | Other actions (blocks, limits, schedules set while signed in and linked) | Yes | No | Yes | App functionality |
| App activity | App interactions (opt-in stats: screens and features used, daily screen time and unlocks, rounded; child mode: foreground app, daily per-app minutes and opens, sent to the linked parent) | Yes | No | Yes (stats asked on first start; child mode is a choice) | Analytics, App functionality |
| App activity | Installed apps (opt-in stats: packages of apps put in a block, top 5 used / blocked apps per day; child mode: launchable apps list sent to the linked parent) | Yes | No | Yes | Analytics, App functionality |
| Device or other IDs | Random install ID for opt-in stats (not the account, Firebase or advertising ID) | Yes | No | Yes | Analytics |
| Location | Approximate location (country and city estimated from the IP address by our self-hosted OpenPanel; the IP is not stored) | Yes | No | Yes | Analytics |

Not collected: precise location, contacts, messages, photos/videos, audio, files, calendar, health, financial info, web
browsing history, crash logs or diagnostics, the full list of apps installed on the parent phone (only the packages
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
| App activity | Other actions (battery level, charging state, Android version, time zone offset, online/last-seen time, requests for more time, permission-lost alerts; Play has no "device info" category) | Yes | No | No | App functionality |
| Personal info | User IDs (child uid) | Yes | No | No | App functionality |

Blocking log: same as the phone app. Vesper Kids keeps the local log in every build and never transmits it (not even
to the linked parent); it only leaves the phone through a user-initiated share (Home, Share blocking log). Not declared.

Neither app has an AI feature or SDK (`verifyManifests` fails if the Firebase AI SDK gets in).

Notes
- The installed-apps list is declared; the app must not use `QUERY_ALL_PACKAGES` (launcher-intent query only).
- Usage Access and Accessibility are declared separately in the permissions declaration forms (other M10 stories).
- Families Policy: the child app is parent-installed, with no ads and no third-party SDKs beyond Firebase. Confirm the
  target-audience answers before submission.
