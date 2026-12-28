# Vesper: Phase 1 implementation plan

This is the engineering plan for Phase 1 (v1.0). Product scope, screens and design tokens live in the v5 spec
[`docs/design/V5_SPEC.md`](design/V5_SPEC.md) (source of truth: `design/Stay Focused v5.dc.html`). Read that first.
`design_handoff_stay_focused_phase1/` is the v2 handoff, kept as history only (the v2 design system has been removed).

Work is tracked as plain GitHub issues and PRs. Every change is meant to be picked up and finished in **one pull request,
reviewed by CodeRabbit**. This document is the shared contract all changes refer to.

---

## 1. Decisions (agreed)

| Topic | Decision |
|---|---|
| Platform | Android only, Kotlin + Jetpack Compose, Material 3 as base, fully custom-themed (dark only) |
| SDK levels | `minSdk = 26`, `targetSdk = 36`, `compileSdk = 37` (Coil 3.6 and Compose 1.12 require it; `targetSdk` stays 36) |
| DI | Hilt (KSP) |
| Persistence | Room (schema exported to `core/data/schemas`) + Preferences DataStore |
| Async | Coroutines + Flow; ViewModels expose a single `StateFlow<UiState>` |
| Navigation | Navigation Compose with **type-safe `@Serializable` routes** |
| Build | Gradle version catalog (`gradle/libs.versions.toml`) + convention plugins in `build-logic/` |
| Packages | `com.dculus.vesper` (main app), `com.dculus.vesper.kids` (Kids app) |
| Two apps | `:app` = self-control + parent. `:kids` = child companion (carries `IsMonitoringTool`, FGS `specialUse`, persistent notification). `:app` never runs as a child's phone: Google Play rejected 0.1.0-rc17 for `isMonitoringTool` in `:app` (22 Dec 2026), so it links to the Vesper Kids listing instead |
| Accounts | **Optional.** "Continue without an account" on sign-in. Self-blocking works with no account; an account is needed only to link a child's phone. The child phone has no account (Firebase Anonymous Auth under the hood) |
| Backend | **Firebase-first**: Auth, Firestore + security rules, App Check, FCM. **No AI in either app** (removed November 2026: Gemini's API terms exclude under-18s; M9 and AI mentions below are history). Client SDKs talk to Firebase directly; **Cloud Functions (TypeScript, 2nd gen, Blaze plan) only where security or clean architecture needs them** (7 functions, see §8). Lives in `/firebase` |
| Infrastructure | **Only Terraform, applied by GitHub Actions** (state in a GCS bucket), for GitHub (repo settings) and GCP/Firebase, in one prod project. See `docs/INFRASTRUCTURE.md` |
| Open source | GPL-3.0. Forks bring their own `google-services.json`; the app **must build and run without it** (Firebase features disabled) |
| Fonts | Plus Jakarta Sans (SIL OFL 1.1), bundled as a variable font; see `docs/FONTS.md` |
| "Use, then rest" | The *use* window counts **foreground time only**. When used up, the app locks for *rest* minutes; the next open after that starts a new window |
| Tests | JUnit4 + Turbine + MockK unit tests (JVM + Robolectric) with Kover coverage; Roborazzi screenshot tests; Compose UI / instrumented tests on Gradle Managed Devices (API 26 + 36); **Maestro** end-to-end flows; Firestore emulator tests for rules/functions; Jest for Functions |
| Quality gates | **Pre-commit hooks** (gitleaks, ktlint, terraform fmt/tflint, actionlint, YAML) + pre-push (detekt, unit tests); **CI** (`ci-pass`): Spotless/ktlint, detekt, Android Lint, unit tests + coverage, screenshot tests, instrumented tests, build; **security**: CodeQL, dependency review, Dependabot, gitleaks, Trivy (IaC), zizmor (workflows); **CodeRabbit** review on every PR |

---

## 2. Module map

```
:app                       Vesper (self + parent)                → feature:*, core:*
:kids                      Vesper Kids (thin shell: app class, launcher, bindings)   → :kidsmode, core:*
:kidsmode                  Child-phone code (link, consent, home, monitoring service, parent rules/commands), used by :kids only → core:blocking, core:usage, core:data, core:sync, core:ui, feature:onboarding
:core:model                Pure Kotlin domain models (Block, Rule, Break, Device, AppInfo, ...)    → (nothing)
:core:analytics            Analytics interface, consent states, event names (no network code)    → (nothing)
:core:ui                   Theme, type, tokens, components (dial, gauge, LED bars, toggle, sheet)  → core:model
:core:update               Google Play in-app update (flexible) + the update sheet                    → core:ui
:core:data                 Room DB, DAOs, DataStore, repositories                                   → core:model
:core:usage                UsageStatsManager queries, installed-apps catalog, aggregation           → core:model, core:data
:core:blocking             AccessibilityService, rule evaluator, engine, block screen                → core:model, core:data, core:usage, core:ui
:core:sync                 Firebase Auth, Firestore, FCM wrappers                                    → core:model, core:data
:feature:onboarding        Welcome, sign-in, permissions, disclosure
:feature:home              Home dashboard, Take a break sheet
:feature:block             Block tab, wizard, templates, All apps
:feature:devices           Devices tab, link/scan/confirm, remote device screen
:feature:insights          Insights
:feature:account           Account, permission health, delete account
/firebase                  firestore.rules, Cloud Functions (TS), emulator tests (deployed by Terraform, never the Firebase CLI)
/web                       Website (Astro + React): privacy policy, account deletion; vesper.dculus.com on Cloudflare
/infra/github              Terraform: repo settings, ruleset
/infra/seed                Terraform: the GCP project, state bucket, keyless GitHub login, CI identities
/infra/gcp                 Terraform: Firebase/GCP resources inside the project
```

`:core:model` is an addition to the handoff's layout. It keeps domain types free of Android so the rule
evaluator and AI parser can be unit-tested on the JVM.

Feature modules **must not depend on each other**. Cross-feature navigation goes through route objects
defined in `:app` (or a small `:core:navigation` if needed). `:feature:*` modules depend on `:core:*` only.

---

## 3. Milestones and dependency graph

| # | Epic | Depends on | Parallelisable inside? |
|---|---|---|---|
| M1 | Foundations | — | Yes, once M1-01 (skeleton) lands |
| M2 | Blocking engine | M1 (M2-05 limits also needs M3-01) | Evaluator ‖ detection ‖ block screen |
| M3 | Usage and Insights | M1 | Data source ‖ apps catalog, then screens |
| M4 | Block wizard + dial | M1, M3-02 (apps catalog) | Yes |
| M5 | Onboarding + permissions | M1 | Yes |
| M6 | Accounts | M1, M5 (sign-in screen shell) | Firebase setup first |
| M7 | Linking | M6 | Rules/data model first |
| M8 | Remote controls | M7, M2 | Command pipeline first |
| M9 | AI block builder | M4 (wizard step 3), M6-01 (Firebase setup) | Parser ‖ Gemini client |
| M10 | Play readiness | All | Mostly docs/console work |

```
M1 ──┬── M2 ─────────────────────┐
     ├── M3 ── M4 ── M9          ├── M8 ── M10
     └── M5 ── M6 ── M7 ─────────┘
```

---

## 4. Change workflow (for agents and humans)

1. **Branch** from `origin/main` (add an issue number to the name when there is one).
2. **Read** the design reference: `docs/design/V5_SPEC.md` and the prototype (open
   `design/Stay Focused v5.dc.html` in Chrome; renders are in `design/screens-v5/`).
   Prototype logic (AI prompt, summary sentences) is in the `<script>` block of that file.
3. **Build** only what the change needs. List anything else as a follow-up issue.
4. **Verify** locally with the *Definition of done* below.
5. **Open a PR** with `Closes #<issue>` when there is one: what changed, how it was tested, pending manual checks.
6. **CodeRabbit reviews the PR** (config: `.coderabbit.yaml`). Fix or answer **every** comment and resolve the threads.
   Never self-approve (`@coderabbitai approve`) or dismiss its review. If CodeRabbit is rate limited, the fallback reviewer
   is **Qodo** (`.pr_agent.toml`; `/agentic_review`).
7. **Merge** (squash) when CI is green, 0 threads are unresolved and every Qodo/Greptile/CodeRabbit finding is fixed or answered.

### Definition of done (every change)

- `./gradlew ciCheck` passes locally (before M1-02 lands: `./gradlew assembleDebug`), and every CI job behind `ci-pass` is green
  on the PR. Once M1-14 has landed, the pre-commit hooks must also pass (`pre-commit run --all-files`).
- New logic has unit tests. Pure logic (evaluator, parsers, formatters, aggregation) is test-first.
- UI matches the prototype: colours, type, spacing, radii and copy. Copy is **final**, so don't reword it.
  Strings go in `strings.xml`.
- New UI components have a `@Preview` and, in `:core:ui`, a Roborazzi screenshot test. Coverage stays above the Kover thresholds.
- A story that adds or changes a user journey adds or extends a Maestro flow in `e2e/flows/` (and instrumented tests where useful). Flows under `e2e/flows/smoke/` gate every PR (`e2e-smoke`, kept under ~5 minutes); the rest run in the full suite (`e2e.yml`). See `e2e/flows/README.md`.
- Add permissions, manifest flags or Play-relevant declarations only when the change needs them, and list each one in the PR description. Never add `QUERY_ALL_PACKAGES`.
- Builds without `google-services.json`.
- CI is green, CodeRabbit approved the PR (or Qodo fallback gate met) with no unresolved threads, and every acceptance criterion is ticked in the PR
  (anything needing a real device or a person is listed in `docs/qa/pending-manual-checks.md`).

---

## 5. Conventions

- **Units:** design px → dp 1:1, font px → sp 1:1.
- **Tokens:** never hard-code colours or radii in features; use `VesperTheme.colors / .type / .shapes / .spacing`.
- **State:** each screen has `XxxRoute` (wires the ViewModel) and a stateless `XxxScreen(state, onEvent)` that previews and tests use.
- **Time:** inject `java.time.Clock` (or a `TimeSource` interface) everywhere; never call `System.currentTimeMillis()` in logic.
- **Strings with numbers, times and days:** `:core:model` returns data (`durationParts`, `daysText`, `BlockSummary`);
  `core/ui/.../text/` words it from resources in the viewer's language and 12/24-hour setting. Never build a sentence
  in code.
- **Languages:** both apps ship in English, Hindi (`values-hi`), Latin American Spanish (`values-b+es+419`), Brazilian
  Portuguese (`values-pt-rBR`) and Indonesian (`values-in`). A new or changed string changes in all five; lint fails on
  a missing one. The list for Android's per-app language setting is `APP_LOCALES` in `AndroidConventionPlugins.kt`. The
  texts are machine translated until a native speaker has read them.
- **Logging:** `Timber`. Never log package names of user apps at INFO level or above in release builds.
- **Privacy:** usage data stays on the device, except for a child phone's status/usage sent to the linked parent. AI receives only the typed sentence.

---

## 6. Domain model (source of truth: `:core:model`)

```kotlin
enum class BlockType { LIMIT, CYCLE, SCHEDULE, NOW, PAUSE }
enum class LimitPeriod { DAILY, HOURLY }
sealed interface BlockTarget { data object ThisPhone : BlockTarget; data class Device(val deviceId: String) : BlockTarget }

data class Block(
    val id: String,
    val target: BlockTarget,
    val type: BlockType,
    val name: String,
    val apps: Set<String>,          // package names chosen one by one
    val limitMins: Int?,            // LIMIT
    val period: LimitPeriod?,       // LIMIT
    val useMins: Int?,              // CYCLE
    val restMins: Int?,             // CYCLE
    val range: TimeRange?,          // SCHEDULE, start/end LocalTime, may cross midnight
    val durationMins: Int?,         // NOW
    val startedAt: Instant?,        // NOW
    val days: DaysOfWeek,           // bitmask Mon..Sun, ignored for NOW
    val enabled: Boolean,
    val createdAt: Instant,
    val source: BlockSource,        // MANUAL, TEMPLATE, AI
    val strictness: Strictness,     // OFF, WAIT, TYPE, LOCKED; this phone only, never synced
    val pauseSecs: Int?,            // PAUSE: 5, 10, 20 or 30
    val categories: Set<AppCategory>, // SOCIAL, GAMES, VIDEO; this phone only, never synced
    val categoryApps: Set<String>,  // what the categories stand for now; filled in on read, never stored
)                                   // enforcement uses allApps = apps + categoryApps
data class BreakSession(val startedAt: Instant, val endsAt: Instant, val lengthMins: Int, val strictness: Strictness)
data class Permissions(val usage: Boolean, val accessibility: Boolean, val overlay: Boolean, val notifications: Boolean)
data class LinkedDevice(val id: String, val name: String, val model: String, val battery: Int?, val currentApp: String?,
                        val online: Boolean, val lastSeen: Instant?, val alerts: List<TamperAlert>,
                        val requests: List<UnlockRequest>, val focusEndsAt: Instant?)
```

**Pause before opening (`PAUSE`)** does not forbid an app: each time it is opened, a countdown (`pauseSecs`, default
10) shows first, then "Don't open" (home screen) or "Open {app}". This phone only: the wizard hides it for a child's
phone, it is not on the wire, and Kids drops such a document.
- The evaluator asks it last: any real block wins, and always-allowed and allowlisted apps are never paused.
- "Open" grants a pass in memory (`PausePasses`), which silences the pause and nothing else (it is not a
  `TemporaryAllowance`). It ends once the app has been away from the front for more than 1 minute, or when it is first
  left 15 minutes or more after the pass began. It never ends while the app is in front.
- A pause writes no `block_events` row (it is not a block that fired) and has no budget or warnings.
- Strict mode: fewer seconds, fewer apps or days, switched off or deleted count as loosening. A pause is "in force" all
  day on its days.

**App categories** let a block on this phone cover "Social", "Games" or "Video", apps installed later included.
- An app's category is the built-in map (`KnownApps.categories`) or else what it declares to Android
  (`ApplicationInfo.category`, or the old "is a game" flag). Only launchable apps count; home screens and the
  never-blocked allowlist are left out. No network lookup and no new permission.
- One place turns categories into packages: `BlockRepository` (`withCategoryApps`), fed by `InstalledCategoryApps`,
  which follows the existing package-change broadcast. Engine, widget, lists and StrictGate read `Block.allApps`.
- A removed app stays a member (remembered in the settings DataStore), so uninstalling neither refunds a shared limit
  nor lets a reinstall slip through.
- Counting is the same as for apps chosen one by one: a limit is shared by all of them; "use, then lock" is per app or
  total, as chosen.
- Strict mode: removing a category is loosening, adding one is not; an app joining is not a change by the person.
- A child's phone has no categories: the wizard hides them and nothing about them is on the wire.

Dial configs (from the prototype `DIALS`):

| Dial | max | step | presets |
|---|---|---|---|
| Break | 120 | 5 | 15, 30, 60, 120 |
| Limit | 180 | 5 | 15, 30, 60, 90 |
| Cycle: use | 60 | 1 | 5, 10, 15, 30 |
| Cycle: rest | 180 | 5 | 15, 30, 60, 120 |
| Block now | 480 | 15 | 30, 60, 120, 240 |

---

## 7. Firestore data model (M7/M8, final in M7-03)

```
users/{uid}                          { displayName, email, createdAt }                 parent profile
users/{uid}/fcmTokens/{token}        { createdAt, platform: android }                  parent's devices, for push
users/{uid}/devices/{deviceId}       { name, model, linkedAt, childUid, online, lastSeen, battery, charging, currentApp, osVersion?, allLocked?, lockedApps?, utcOffsetMins?, familyVersion?, focusEndsAt }
users/{uid}/devices/{id}/blocks/{blockId}     Block (target = this device)
users/{uid}/devices/{id}/commands/{cmdId}     { type, payload, createdAt, status: pending|done|failed|expired, ackAt?, expiresAt? }  (expiresAt = createdAt + 30 days; TTL policy deletes it)
users/{uid}/devices/{id}/settings/limits      { dailyMins?, bedtime?: {start, end, days}, updatedAt }   parent-set, for the whole phone; absent field = off
users/{uid}/devices/{id}/requests/{reqId}     { app, minutes, status: pending|approved|denied, createdAt, decidedAt? }
users/{uid}/devices/{id}/alerts/{alertId}     { kind: permission_lost|unlinked|offline, permission?, createdAt, dismissed }
users/{uid}/devices/{id}/usage/{yyyy-MM-dd}   { totalMins, apps: [{pkg, label, mins, opens}], hourly?: [24 × minutes 0..120, 120 for a repeated DST fall-back hour] }
users/{uid}/devices/{id}/apps/{pkg}           { label }               child's launchable apps
rateLimits/{uid_action}              Functions only, no client access
linkTokens/{token}                   { childUid, model, createdAt, expiresAt (<= now + 15 min), code (6 digits), status: open, claimedBy? }
                                     token = the 8-character link code (Crockford base32); older Kids apps: 16..128 base64url, <= 5 min
                                     claimedBy, code (server-chosen), deviceId, deviceName, parentName and later statuses (claimed|used|declined) are set by Functions only
```

### Family controls: daily limit, bedtime, bonus time

- The parent writes `settings/limits` directly (merge per field, so it is queued offline). The child mirrors it into DataStore, so it holds offline and after a reboot; unlinking clears the copy.
- `familyVersion` (1) is device info written by a Kids app that enforces these. Without it the parent app shows "Update Vesper Kids" and offers nothing. It is a separate update from the heartbeat, so rules that lag behind do not stop status reports.
- Bonus time is the command `BONUS_TIME` `{mins: 1..120, pkg?}`, applied once per command id. Without `pkg` it is added to the daily limit of the day, in the child's zone, on which the command was created. With `pkg` it is a temporary allowance, exactly like an approved request.
- Evaluator reasons `BEDTIME` and `TOTAL_LIMIT`, blocked until the window ends or the next local midnight. Total usage is today's screen time counted like the total the child reports, including the running session.
- The always-allowed apps win over everything. An allowance (approved request or app bonus) also opens the app during bedtime and past the daily limit.
- Self-blocking `:app` has no `FamilyRulesSource`, so these inputs stay empty there.

### Security rules (`firebase/firestore.rules`, tested in `firebase/rules-tests`)

Deny by default. Parent = non-anonymous user with `auth.uid == uid`. Child = user whose uid equals the device's `childUid`.

| Path | Parent | Child |
|---|---|---|
| `users/{uid}` | read; create (`displayName`, `email`, `createdAt` = server time); update `displayName`/`email`; no delete | none |
| `fcmTokens/{token}` | read, write, delete own | none |
| `devices/{id}` | read; **no create/update/delete** (Functions only) | read own; update only `battery`, `charging`, `currentApp`, `online`, `lastSeen` (server time), `focusEndsAt` (null or <= 8 h ahead), `osVersion` (optional string <= 50, e.g. `15`), `allLocked` (boolean: the child mirrors "all apps locked"; absent means false), `lockedApps` (optional list of at most 300 entries: the child's durable lock list; the parent cannot write it), `familyVersion` (optional integer 1..1000), `utcOffsetMins` (optional integer -720..840: the child's UTC offset, so the parent shows usage for the child's own day); the status fields must stay present, so `approveLink` creates the doc with all of them: `online` and `charging` as booleans, `battery`, `currentApp` and `lastSeen` possibly null |
| `blocks` | read, create, update, delete (whitelisted keys, enums and the fields each block type needs; device must exist) | read |
| `commands` | read; create only (fixed schema, `status: pending`, server `createdAt`, optional `expiresAt` 1 to 90 days ahead, type from the fixed list `BLOCK_APP`, `UNBLOCK_APP`, `START_FOCUS`, `STOP_FOCUS`, `APPROVE_REQUEST`, `DENY_REQUEST`, `SYNC_BLOCKS`, `REMIND_PERMISSION`, `LOCK_ALL`, `UNLOCK_ALL`, `BONUS_TIME` (`mins` 1..120, optional `pkg`), payload fixed per type with bounded values; `LOCK_ALL`/`UNLOCK_ALL` carry an empty payload) | read; update a `pending` command only: `status` (done/failed/expired) and `ackAt` |
| `settings/limits` | read; create/update (`dailyMins` optional 30..720, `bedtime` optional `{start, end: HH:mm, different, days: 1..127}`, `updatedAt` = server time; device must exist), delete | read |
| `requests` | read; decide a pending one (`status` approved/denied, `decidedAt`) | read; create (`app` <= 255, `minutes` 1..480, `pending`) |
| `alerts` | read; update only `dismissed` | read; create (`kind` from the list, `dismissed: false`) |
| `usage/{date}` | read | read; write (`yyyy-MM-dd` id, `totalMins` 0..1440, <= 300 apps, optional `hourly`: exactly 24 whole numbers 0..120; older Kids builds omit it) |
| `apps/{pkg}` | read | read; write `label` (<= 100), delete |
| `linkTokens/{token}` | none | create with `childUid == auth.uid`, `expiresAt` in (now, now + 15 min] for an 8-character link code (`^[0-9A-HJKMNP-TV-Z]{8}$`) or (now, now + 5 min] for a 16..128 character token, no `claimedBy`; read own (the child) or claimed (the parent); no update/delete |
| `rateLimits/**`, anything else | none | none |

**Linking phones that are apart.** The Kids phone shows the link code as a QR code and as text (`K7QM-2XPD`), and can
send it to the parent with `https://vesper.dculus.com/l#<code>`. The code is in the URL fragment, so it never reaches
the web server; the `/l` page loads no analytics. `web/public/.well-known/assetlinks.json` lets the parent app open the
link itself (fingerprints as in `infra/gcp/terraform.tfvars`; update both together). The parent can also type the code.
A link never claims by itself: the parent confirms first. Then both phones compare the 6-digit match code and the child
taps Allow, as for a scan. 40 random bits are enough because guessing needs `claimLinkToken` (App Check, 30 calls per
account per hour, failed ones included). An older parent app cannot read a new Kids app's QR code, so ship both together.

Every client timestamp (`createdAt`, `decidedAt`, `ackAt`, `lastSeen`) must equal the server time (Block `createdAt`/`startedAt` and `focusEndsAt` are plain timestamps). The list contents of `usage.apps` and
`blocks.apps` are only bounded by size (rules cannot iterate lists); readers must parse defensively.

---

## 8. Backend: Firebase-first, Functions only when needed

**Default:** the apps use Firebase client SDKs directly. Security comes from **Firestore security rules**
(deny by default, field-level validation, tested in CI) and **App Check** (Play Integrity) enforced on Firestore,
the callable Functions and AI Logic.

**A Cloud Function is used only when one of these is true:**
1. It needs credentials that must never ship in an app (sending FCM).
2. It writes across trust boundaries (child data into a parent's tree) and must be atomic.
3. It must finish completely even if the client dies (deleting data).

| Function | Type | Reason | Story |
|---|---|---|---|
| `claimLinkToken` | callable (parent) | 2: atomic claim, rate-limited, can't be replayed | M7-07 |
| `approveLink` | callable (child) | 2: creates the device doc in the parent's tree | M7-07 |
| `unlinkDevice` | callable (parent or child) | 3: complete recursive delete + notify | M7-09 |
| `deleteAccount` | callable (user) | 3: complete deletion (Play requirement) | M6-06 |
| `notifyParent` | Firestore trigger | 1: FCM push for unlock requests | M8-05 |
| `notifyParentAlert` | Firestore trigger | 1: FCM push for lost-permission alerts (unlink is pushed by `unlinkDevice`) | M8-06 |
| `notifyParentResolved` | Firestore trigger (alert updated) | 1: FCM push when a lost permission is on again | none |
| `notifyOffline` | scheduled, hourly (Cloud Scheduler) | 1: FCM push for a phone silent for 24h, once per silence; nobody is running on a phone that stopped reporting | none |
| `sendWelcomeEmail` | Firestore trigger (`users/{uid}` created) | 1: needs SES credentials that must never ship in an app. Sends one welcome email to the **Auth account's own address** (never the client-written `email` field); signs in to AWS with its Google identity (no stored key); least-privilege service account (Auth read-only); not retried; no personal data in logs. Infra: `infra/aws`. | none |

**Done without Functions:** parent → child commands (child's foreground-service Firestore listener), child status, usage,
app list, requests and alerts (direct writes guarded by rules), the offline label on screen (derived from `lastSeen` on the parent),
AI (Firebase AI Logic from the app).

**Firestore rules** are the main security boundary for everything done without Functions: see the table in section 7.
Device docs, link-token claiming and deletes are denied to clients and go through Functions only.

**Every callable Function** uses the shared secure wrapper from M7-02: App Check enforced, auth and role checked in code,
`zod` input validation, per-uid rate limits, its own least-privilege service account, and no personal data in logs.
**A scheduled Function** (`notifyOffline`) is private too: only its own service account may invoke it, through Cloud
Scheduler with an OIDC token, and it reads nothing from the request.
**Every event-triggered Function** (`notifyParent`, `notifyParentAlert`, `notifyParentResolved`, `sendWelcomeEmail`) has no caller to authenticate:
it is private (no public invoker; only its own Eventarc service account may call it), validates the event data with `zod`,
relies on the originating write's `firestore.rules`, takes its recipients from trusted sources (the parent's FCM tokens,
the Auth account's email; never client-written fields), has its own least-privilege service account, is not retried when
a duplicate would be worse than a miss, and keeps personal data out of errors and logs.
Deployed only by Terraform (M7-02), never by `firebase deploy`.

---

## 9. Out of scope for Phase 1

Lock/Strict modes, Device Admin, website/Reels blocking, notification blocking, Pomodoro, widgets,
admin/team groups, monetisation. See the phase plan.
