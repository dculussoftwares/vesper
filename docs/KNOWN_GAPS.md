# Known gaps: child phone sync

Found in the December 2026 review of the parent/child flows. None of these is fixed yet; each is small and independent.

| Gap | Where | Effect | Suggested fix |
|---|---|---|---|
| Locked app with no row | `RemoteDeviceViewModel.appRows` | A locked package that is not in the app list or today's usage is not shown, so the parent cannot unlock it | Add rows for locked packages missing from both sources |
| Lock state is replayed from commands | `RemoteDeviceRepository.observeLocked` | If commands are pruned or expire, the parent's lock state resets | Have Kids write per-app lock state to the device doc and read that |
| Time zones | `ChildPhone`, `RemoteDeviceViewModel` (`isAroundToday`) | Child usage is compared with the parent's date; different zones can show 0 around midnight | Compare against the child's own day, or accept the newest day within 24 h in both places |
| Yesterday shown as today | `RemoteDeviceViewModel` usage flow, `ChildReporter.upload` | With no use today, the parent can show yesterday's total as today's | Have Kids upload an empty day, or compare dates strictly |
| No empty state before first sync | `RemoteDeviceScreen` Blocks and Apps sections | Sections render blank | Add "waiting for the phone's first sync" copy (needs design copy) |
| Unlink leaves `allLocked` | `ParentRulesMirror.clear()` in `kids/` | The old parent's device doc keeps `allLocked = true` | Call `remote.setAllLocked(false)` before clearing |
| `hourly` is written, not read | `RemoteDeviceRepository.toUsage()` | Probably harmless; the hourly chart reads `LinkedDevice.hourlyMins` | Drop the field from the upload or read it |
| Provisional disclosure sheet | `AccountScreen.kt` ("PROVISIONAL: M5-05") | Possible duplicate of the shared `AccessibilityDisclosure` | Swap in the shared component after checking the copy |
| Fake as a default argument | `ChildPhone.none()` | A `core/sync` fake is referenced from production code | Make `ChildPhone` a required parameter and update the `app` tests |
| Stale milestone comments | `CommandModule`, `BlockDecisionSource`, `EngineModule`, `EngineHealth`, `AccountViewModel` | Misleading comments | Reword |
