# Reliability: keeping blocking alive

Blocking has two foreground-app sources (`ForegroundAppService`, the "standard" usage poller) and one engine
(`BlockingEngine`). `EngineModeArbiter` picks exactly one source at a time (`resolveEngineMode`), so time is never booked
twice. This page covers what keeps a source alive and what happens when it dies.

## Why it needs this

- AOSP does not rebind an accessibility service whose process was killed (low memory, OEM task killers). It goes into the
  "crashed" set and stays in `Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES`, so Settings shows it on while it is dead,
  until the user toggles it.
- The accessibility binding gives the process foreground-grade priority only while the screen is awake. An app's own
  foreground service is what keeps the process alive overnight.
- Android 12+ refuses to start a foreground service from the background (`ForegroundServiceStartNotAllowedException`, an
  `IllegalStateException`), also from `startForeground()` inside `onStartCommand`. Exempt: the user turned battery
  optimisation off for the app.
- "Restricted" battery use (`ActivityManager.isBackgroundRestricted`, API 28+) stops everything in the background.

## What is never blocked

`AndroidBlockAllowlistProvider` lists the packages no break, focus session, lock or block can cover: Vesper, the
launcher, System UI, Settings, the permission dialogs, the default and preinstalled dialers, the default SMS app,
telephony and the in-call screens makers ship apart from the dialer (Samsung `com.samsung.android.incallui`,
`com.android.incallui`), emergency information and alerts, and clock apps (known maker packages, the preinstalled apps
that answer `SHOW_ALARMS` / `SET_ALARM`, and two popular alarm apps). A block or lock that names one of them does
nothing. An installed app cannot join the list by declaring the alarm intents.

"Always allowed apps" (Account, `SettingsRepository.alwaysAllowedApps`) is separate: it only exempts an app from
breaks, focus sessions and "lock all apps". A block or manual lock on the same app still applies. Vesper Kids has no
screen for it, so on a child's phone the set is always empty.

## Standby service

`BlockingService` (phone app) runs whenever `standbyPossible` holds (Usage access + Display over other apps), also while
Accessibility is the source. With Accessibility working it only keeps the process alive: the usage poller and the
`STANDARD` owner of `EngineLifecycle` stay off. The service follows the arbiter's mode: `STANDARD` starts the
`StandardEngineSession`, anything else stops it. It stops itself only when the engine becomes impossible. After a
`START_STICKY` restart nothing is bound, so the arbiter picks `STANDARD` immediately; if Accessibility reconnects, it takes
over. Its notification says which source blocks ("Blocking with Accessibility", "Blocking with usage access", "Standing
by") and is updated on mode changes with `setOnlyAlertOnce`. Kids: `MonitoringService` is already always on and hosts the
same arbiter-driven engine through `KidsStandardEngine`.

`startForeground` goes through `promoteToForeground` / `guardedStartForeground`: a refusal is logged, the service calls
`stopSelf()` and returns `START_NOT_STICKY` instead of crashing the process.

## Liveness

`AccessibilityStatus.isEnabled` reads the setting only. `AccessibilityStatus.isRunning` asks `AccessibilityManager` for the
bound services (`FEEDBACK_ALL_MASK`); if that fails it answers "running" so a failed read never raises a false alarm.
`Permissions.accessibilityRunning` / `accessibilityStuck` carry it: the permission screens, Profile and Kids Home say "Turn
Vesper off and on again in Accessibility settings", and Kids `PermissionWatcher` treats it as lost Accessibility (same
`accessibility` alert value, same 10 s confirm).

## Stale detection

`AccessibilityStaleMonitor` runs inside the standby service (and Kids' `KidsStandardEngine`). Every 10 s, while the mode is
`ACCESSIBILITY`, the screen is on and rules are active, it reads the newest Usage Stats resume event. If it is more than 15 s
newer than `accessibilitySeenAt` (the service's last event or connect time, but not earlier than the screen coming on)
`isAccessibilityStale` is true: the monitor sets `accessibilityStale` and the arbiter resolves to `STANDARD`. The next
accessibility event clears it and the mode goes back. It also refreshes the arbiter on every tick, since Android has no
callback for permission changes.

## Watchdog

`EngineWatchdogWorker` (WorkManager, unique, 15 minutes, `ExistingPeriodicWorkPolicy.KEEP`, enqueued from both
applications) refreshes the arbiter, restarts through the app's `WatchdogHost` (phone: `StandardEngineStarter.sync()`; Kids:
`MonitoringLauncher.sync()`) and, in the phone app only, calls `watchdogProblem`: with active rules and mode `OFF`, or
"Restricted" background use, it posts one low-importance notice ("Blocking problems" channel, at most once per 6 hours,
removed when healthy) that opens Profile. Kids only restarts: the parent is alerted by `PermissionWatcher`.

## OEM autostart

`OemAutostart` lists the known autostart / protected-app screens for Xiaomi, Oppo/Realme, Vivo, Huawei/Honor, Samsung,
OnePlus, Asus and Tecno/Infinix/itel. Without `QUERY_ALL_PACKAGES` the app cannot resolve them, so it just tries `startActivity` per component
and catches `ActivityNotFoundException` / `SecurityException`, falling back to App info.

## Battery steps per phone and Android version

`BatteryGuidance` shows the steps for `OemFamily.fromManufacturer(Build.MANUFACTURER)` and
`OemFamily.stepsRes(Build.VERSION.SDK_INT)`. Makers rename these screens between releases, so most families have more than
one list (`sf_battery_steps_*`), split at the Android versions where the menus changed (Samsung One UI 3 / 4-6 / 7+,
ColorOS and OxygenOS before and after Android 12/13, Xiaomi MIUI 10-11 vs 12+, vivo, Pixel / Motorola before and after
Android 12). Only public `Build` values are used, no system-property reflection. Nothing OS uses the stock Android steps.
When a maker changes its menus, edit the array and the `stepsRes` boundary; `BatteryGuidanceTest` checks each boundary.
The sheet also reads `PowerManager.isIgnoringBatteryOptimizations` (again when the window regains focus after Settings)
and says whether step one is done; autostart screens cannot be read, so those steps stay unchecked.

## Foreground seed

When Accessibility connects and Usage access is granted and the screen is on, `ForegroundSeeder` feeds the newest resume
event of the last 10 minutes to the tracker (unless a real window event got there first), so an already open blocked app is
blocked at once.

## Which app is in front (Accessibility mode)

A window event is not proof that an app is in front: our own timer tab and block screen, volume panels, chat heads and
side bars raise one while the app underneath stays in use. `ForegroundVerifier` takes an event for a known activity at
once; any other window only when the newest Usage Stats resume is for the same package (asked again for up to ~4 s,
since a starting window can come before the resume). Every 2 s, while the screen is on and rules are active, it also
adopts a resume the service never reported. Without Usage access events are taken as they come, and the tracker's
filters (own windows, System UI, keyboards, vendor overlays) are all there is.

The other way to know, `getWindows()`, is not used: it needs `canRetrieveWindowContent`, which would let the service
read the screen.
