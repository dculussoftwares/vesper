# Analytics (opt-in, anonymous)

Vesper (the parent/self app) can send anonymous usage stats to our **self-hosted OpenPanel**
(`analytics.dculus.com`, project `vesper`). Vesper Kids never sends any. The website sends cookieless page views and
clicks to the same project.

After the same "yes", the app also sends its events to **Google Analytics** through Firebase (property `Vesper`,
557259025), without app names. The website uses it too, with no banner: its cookies
are off in the EEA, UK and Switzerland, and ad features are off everywhere.

## Promise (shown on the consent screen; keep the code true to it)

- Crash reports are part of the same "yes": before it nothing about a crash is written down, and turning stats off
  deletes what was not sent. They hold exception class names and our own stack frames, never exception messages, and
  go to our own server only, never to Google.
- No usage stats are sent until the person taps **Share anonymous stats**. Undecided and "No thanks" drop every event
  on the phone before it is written anywhere. One lock orders consent, queue and sends: after "No thanks" no earlier
  event goes out, even one mid-upload, and an interrupted "no" is finished before the next upload.
- "No thanks" sends one anonymous `consent_declined` event (app version only: no id, no Android version), so we can
  count how many decline.
  Turning stats off later in Account sends one anonymous `analytics_turned_off`, clears the queue and forgets the id.
- Never sent: names, emails, typed text, uids, link codes, phone names, website addresses. Durations and counts are
  rounded or bucketed (`AnalyticsBuckets`). App package names only for apps in a block and the daily top 5.
- App names never go to Google: `app_usage_daily` and `blocked_app_daily` are skipped, `package` and `apps` are removed
  (`GoogleAnalyticsEvent`). No advertising ID, no ad signals.
- A "yes" holds for the text it was given to. When the consent screen promises something new, raise
  `CONSENT_TEXT_VERSION` (`AnalyticsStore`): people who said yes are asked again and nothing is sent until they answer.
- Never sold. Once a year we share what we learn about the time we all lose to our phones (email to account holders).
- The privacy policy (`web/src/pages/privacy.astro`) and Play Data safety (`docs/play/DATA_SAFETY.md`) describe this.
  Change all three together.

## How it works

| Piece | Where |
|---|---|
| Interface, consent states, event names | `:core:analytics` (`Analytics`, `AnalyticsConsentController`, `AnalyticsEvents`, `NoAnalytics`) |
| Client: consent store, on-disk queue, sender, workers | `:app` `com.dculus.vesper.analytics` |
| Consent screen (before anything else, once) | `ConsentScreen.kt`, gated in `MainActivity` |
| Turn off / on later | Account → Preferences → Share anonymous stats |
| Crash reports | `CrashRecords.kt` (uncaught exceptions), `ExitHistory.kt` (ANR, native, low memory; Android 11+), `CrashReporter.kt` (queues them on the next start) |
| Google Analytics (app) | `GoogleAnalytics.kt`; collection is off in the manifest until `grant()`, off and reset on `decline()` |
| Google Analytics (website) | `web/src/components/GoogleAnalytics.astro`; live site only, consent mode by region |
| Kids | binds `NoAnalytics` (`kids/.../NoAnalyticsModule.kt`); never depends on `:app` |
| Transport | `POST https://vesper.dculus.com/_e/track` → Cloudflare Worker (`dculus-infra`, `analytics-ingest.js`) → OpenPanel |

The app authenticates like the website: OpenPanel accepts the public `Android app` client id when the `Origin` is
`https://vesper.dculus.com` (the project's allowed domain). There is no secret in the APK. The user agent
`Vesper/<version> (Linux; Android <n>)` is not a browser's, so OpenPanel does not mark the events as bots.

Debug builds log events instead of sending them; build with `-Pvesper.analytics.debugUpload=true` to send.

## Events

Every app event carries: `app_version`, `version_code`, `android_api`, `language`, `install_source`
(play/other/unknown), `days_since_install` (bucket), `signed_in`, `linked_phones` (bucket).

| Event | Properties | When |
|---|---|---|
| `consent_accepted` | | "Share anonymous stats" (first event of an install id) |
| `consent_declined` | `app_version` only, anonymous | "No thanks" on the consent screen |
| `analytics_turned_off` | `app_version` only, anonymous | Switch turned off in Account |
| `app_open` | | Each app start (while sharing) |
| `app_crash` | `kind` (crash/anr/native/low_memory), `exception`, `frames`; `app_version` and `version_code` are those of the run that failed | Next app start; at most 5 a day, the same one once a day. OpenPanel only |
| `screen_view` | `screen` (route name, no arguments) | Every navigation |
| `daily_summary` | `screen_time_minutes`, `unlocks`, `blocks_fired`, `active_blocks`, `goal_met` | Once a day, previous day |
| `app_usage_daily` | `package`, `minutes`, `rank` | Once a day, top 5 apps of the previous day |
| `blocked_app_daily` | `package`, `count` | Once a day, top 5 blocked apps of the previous day |
| `signup_completed` / `signin_completed` | `method` (email_new/email/google) | Auth succeeded |
| `auth_failed` | `method`, `reason` | Auth failed |
| `account_skipped` | | "Continue without an account" |
| `permission_granted` | `permission` (usage/accessibility/overlay/notifications/battery) | Turned on while onboarding |
| `a11y_disclosure` | `choice` (agreed/declined) | Accessibility disclosure answered |
| `onboarding_completed` | `granted_count` | Bottom button on the permissions screen |
| `wizard_opened` | `target` (self/child), `template` | New block wizard opened |
| `wizard_step` | `step` (2, 3) | Wizard advanced |
| `block_created` / `block_edited` / `block_deleted` | `type`, `target`, `app_count`, `apps` (both only the apps chosen one by one), `categories` (social/games/video, comma separated, absent when none; own server only, never Google), `minutes`, `template`, `strictness` (off/wait/type/locked); `type` includes `PAUSE` (pause before opening, no `minutes`) | Saved / deleted |
| `pause_shown_result` | `result` (opened/left); no app name | "Pause before opening" screen answered: "Open" or "Don't open" (Back counts as left) |
| `block_toggled` | `enabled`, `target` or `screen` | Block switch |
| `quick_lock` | `enabled`, `package`, `target` | All apps tab lock / child app lock |
| `break_started` | `minutes` | Take a break |
| `break_ended` | `early` | Ended early |
| `strict_challenge` | `kind` (wait/type/locked), `outcome` (passed/abandoned/emergency) | A strict block or break asked before being loosened |
| `widget_added` | | First home screen widget placed on the phone |
| `widget_break_tapped` | | "Take a break" on the widget (opens the app) |
| `tile_break_tapped` | | Quick Settings tile tapped (opens the app, also while a break runs) |
| `link_completed` / `link_failed` | `reason` | Linking a child's phone |
| `request_answered` | `decision` (granted/declined), `minutes` | More-time request |
| `remote_lock` | `enabled` | Lock / unlock all apps on a child phone |
| `focus_started` | `minutes` | Focus on a child phone |
| `reminder_sent` | | Permission reminder to a child phone |
| `phone_unlinked` | | Child phone unlinked |
| `insights_range` | `range` | Day / Week |
| `goal_changed` | `minutes` (rounded) | Daily screen-time goal saved on Home |
| `sign_out` / `account_deleted` | | Account |

### Reading a crash

`exception` is the chain of class names, outermost first. `frames` holds up to five `com.dculus.vesper` frames, root
cause first, separated by `;`. ANRs have frames only; native crashes and low-memory kills (counted only while the app
or its blocking service was running) have neither. Below Android 11 only `crash` is reported.

Release builds are obfuscated by R8. Every release keeps `vesper-v<version>-mapping.txt` as a GitHub release asset
(and uploads it to Play). Take the one that matches the event's `app_version`, write the exception name on one line
and each frame on its own line after `at `, then run `retrace`:

```text
java.lang.IllegalStateException
    at com.dculus.vesper.analytics.a.b(SourceFile:12)
```

```bash
$ANDROID_HOME/cmdline-tools/latest/bin/retrace vesper-v1.2.0-mapping.txt trace.txt
```

`config/proguard/proguard-rules.pro` keeps our package names (`-keeppackagenames`) so that R8 cannot move our
classes out of `com.dculus.vesper`, which would leave their frames out of the report.

In Google Analytics `screen_view` carries `screen_name` instead of `screen`.

Website (`web/`, client `Website`): `screen_view` (automatic), outgoing links (GitHub etc., automatic),
`play_cta_clicked` (`app`, `position`: header/hero/kids-section/closing/kids-hero/kids-closing),
`delete_account_requested`. Play links carry `referrer=utm_source=vesper.dculus.com&utm_medium=website&utm_campaign=<position>&utm_content=<position>`
so Play Console → Acquisition shows installs per button.

## Dashboards (OpenPanel → project `vesper` → Dashboards)

Built on 2026-12-03 (ids `overview`, `onboarding`, `blocks`, `time-we-lose`, `family`, `website`). Website charts
filter on `app_version` being empty, since only app events carry it.

| Dashboard | Charts |
|---|---|
| Overview | Active users (DAU/WAU/MAU of `app_open`), new opt-ins (`consent_accepted`), opt-in rate (`consent_accepted` vs `consent_declined`), app versions, countries, Android versions, install source |
| Onboarding | Funnel: `consent_accepted` → `screen_view` SignIn → `signup/signin_completed` or `account_skipped` → `onboarding_completed`; `permission_granted` by permission; `a11y_disclosure` by choice; `auth_failed` by reason |
| Blocks | Funnel `wizard_opened` → `wizard_step` 2 → 3 → `block_created`; `block_created` by type and by template; most blocked apps (`apps`); `break_started` and early ends; retention of `app_open` |
| Time we lose | Average `daily_summary.screen_time_minutes`, unlocks, goal met %, `app_usage_daily` minutes by package, `blocked_app_daily` by package (feeds the yearly email) |
| Family | Funnel `screen_view` LinkScan → `link_completed`; `link_failed` by reason; `request_answered` by decision; remote locks and focus |
| Website | Visitors, referrers and UTM, `play_cta_clicked` by position, pages, countries |
