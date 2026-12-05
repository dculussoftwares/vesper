# Blocking engine test matrix (M2-09)

How the engine behaves when the platform interrupts it. "Design" says why it is expected to work and which automated test
covers it; the device columns are filled in by whoever runs the manual check
(see `docs/qa/pending-manual-checks.md`). Result key: `OK`, `FAIL (issue #n)`, `n/a`, `-` (not run yet).

Devices: **Pixel** = Pixel emulator or phone, API 36; **API 26** = emulator with API 26 (minSdk); **Samsung** = One UI
phone; **Xiaomi** = MIUI/HyperOS phone.

## What the engine keeps where

| State | Stored in | Survives |
|---|---|---|
| Blocks, locked apps, breaks, focus session | Room / DataStore | reboot, process death, force-stop |
| Cycle ("use, then rest") progress | Room (`CycleStateStore`) | reboot, process death |
| Foreground app, current stay, shown block screen | memory (`ForegroundAppTracker`, `BlockingEngine`) | nothing; rebuilt from the next window event |

The engine runs inside the accessibility service (`ForegroundAppService`): it starts in `onServiceConnected` and stops in
`onUnbind`/`onDestroy`. `EngineHealthMonitor.health` (`serviceBound`, `lastEventAt`, `accessibilitySeenAt`,
`accessibilityStale`) is what M5-03 and M6-05 read. The standby foreground service, liveness check, stale detection and
watchdog that cover a dead or frozen service are described in `docs/blocking/reliability.md`.

## Matrix

| # | Scenario | Expected | Design / automated coverage | Pixel | API 26 | Samsung | Xiaomi |
|---|---|---|---|---|---|---|---|
| 1 | Reboot with a block active | Service is rebound by the system (`serviceBound` true, `lastEventAt` null until the first window change), engine reads blocks from storage, the next window change into a blocked app shows the block screen. | Storage is the source of truth; `onServiceConnected` resets the tracker and starts the engine. `EngineHealthMonitorTest`, `BlockingEngineTest` | - | - | - | - |
| 2 | Process death (`adb shell am kill`, or an LMK / OEM kill) during a block, a break and a cycle | Break countdown and persisted cycle progress are right after reopening. **AOSP does not rebind an accessibility service whose process was killed**: it lands in the "crashed" set and stays listed in `ENABLED_ACCESSIBILITY_SERVICES`, so Settings shows it on while it is dead. Mitigated three ways: the standby `BlockingService` (foreground, `START_STICKY`) restarts with the process and, with the service not bound, the arbiter picks STANDARD at once; `AccessibilityStatus.isRunning` (bound-services list) makes the screens say "turn Vesper off and on again" (Kids alert it as `accessibility`); the 15-minute watchdog restarts the service and, with rules but no engine, posts one notice. Foreground time since the last evaluation (at most 30 s, `MAX_IDLE_MS`) is not booked | Break end and cycle state are persisted timestamps; `BlockingEngineTest` (restart of the run); `EngineModeTest`, `StandardEngineStarterTest`, `EngineWatchdogTest`, `AccessibilityStatusTest` | - | - | - | - |
| 3 | Force-stop from Settings | Blocking stops (Android turns the service off). `serviceBound` is false and `AccessibilityStatus` reports it off; the screens that tell the user and link to the setting are M5-03 and M6-05, which consume this | `AccessibilityStatusTest`, `EngineHealthMonitorTest` | - | - | - | - |
| 4 | Service toggled off and on | Engine stops, then restarts without double counting time; stale foreground app is dropped | `BlockingEngineTest` (stop/start), tracker reset in `onServiceConnected` | - | - | - | - |
| 5 | Split-screen with a blocked app in one pane | Block screen appears when the blocked app's window becomes active. The block screen sends the user home, which affects the whole screen, not just the blocked pane (expected, record what you see) | Window events come from both panes; `ForegroundAppTrackerTest` | - | - | - | - |
| 6 | Picture-in-picture of a blocked app (video call or player) | The block screen takes the foreground; the PiP window is closed or covered. Known risk: a PiP window that keeps playing is not an activity change; if it still plays, file an issue | Manual only | - | - | - | - |
| 7 | Update of a blocked app (Play Store or `adb install -r`) | Block persists (stored by package name); the service stays bound | Package name does not change; nothing to re-register | - | - | - | - |
| 8 | Update of Vesper itself | The system rebinds the service after the update; blocks and cycles intact | As row 1 | - | - | - | - |
| 9 | Device language change while a block is shown | Block screen and app text switch language, block stays | Resources are resolved per configuration; the engine holds no localised text | - | - | - | - |
| 10 | Clock or time-zone change | Schedules re-evaluate at once; the jump is never counted as usage | `BlockingEngineTest` (clock changes), M2-08 | - | - | - | - |
| 11 | Keyboard, notification shade, other overlays | Never counted or blocked as the foreground app | `ForegroundAppTrackerTest` | - | - | - | - |
| 12 | OEM background kill (battery saver, MIUI "autostart" off) | Service stays bound after the app is swiped from recents; if it does not, M5-06 guidance applies, and on Xiaomi, Oppo/Realme, Vivo, Huawei/Honor, Samsung, OnePlus and Asus phones the "Keep Vesper running" card (Profile in the phone app, Home and the permission setup in Kids) opens the maker's autostart screen (`OemAutostart`, falls back to App info). "Restricted" battery use shows a "Background use" row with a button to App info | M5-06; `OemAutostartTest`, `AccountScreenTest` | n/a | n/a | - | - |
| 13 | Accessibility frozen but still bound (events stop, service alive) | While Accessibility is the source, the screen is on and rules exist, Usage Stats is read every 10 s; an app change more than 15 s newer than the service's last sign of life marks it stale and the arbiter hands over to STANDARD. The next accessibility event hands back. While handed over the block screen, pill and timer use the overlay surface, not the frozen service's | `AccessibilityStaleMonitorTest`, `EngineModeTest`, `SurfaceChoiceTest` | - | - | - | - |
| 14 | Vesper opened while an app is already in front, Accessibility just connected | The newest resume event of the last 10 minutes seeds the tracker, so that app is blocked at once (a real window event that arrived first wins) | `ForegroundSeederTest` | - | - | - | - |

## Known limits found while writing this

- After a rebind the engine used to learn the foreground app only from the next window-state event (the service does not
  read window content, by Play policy). Mitigated (row 14): with Usage access granted, `onServiceConnected` seeds the
  tracker from the newest resume event of the last 10 minutes. Without Usage access the old limit still applies: the
  app is blocked at the next app switch or screen on.
- A crash-killed accessibility service is not rebound by Android (row 2). Mitigated, not removed: with Usage access and
  Display over other apps the standby service takes over by itself; without them the person is told (screens, watchdog
  notice) and must switch the service off and on.
- Android 12+ refuses foreground-service starts from the background unless the user disabled battery optimisation for
  the app; a refused start is logged and tried again at the next app open or watchdog run.
- Rows 5 to 9 and 12 need a real or emulated device; they are listed in `docs/qa/pending-manual-checks.md`.
