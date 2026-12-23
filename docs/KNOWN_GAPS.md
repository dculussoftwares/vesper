# Known gaps: child phone sync

From the December 2026 review of the parent/child flows. Fixed items are listed at the end; the rest wait for a decision.

## Open

None.

## Fixed

- Old commands are pruned: the parent writes `expiresAt` (30 days after sending) and a Firestore TTL policy on `commands.expiresAt` deletes them. Commands sent before this have no `expiresAt` and stay until removed by a one-off cleanup.
- Time zones and yesterday shown as today: the Kids phone reports its UTC offset (`utcOffsetMins` on the device doc, stamped on every status write). The parent computes each phone's own date from it (`LinkedDevice.localDate`; the parent's zone for a Kids build that reports no offset) and matches the usage day strictly, on the remote device screen, the device list, the Blocks tab and the wizard. The privacy policy and the Play Data safety notes mention the time zone offset; the Play Console form itself must be updated by the owner.
- A locked app that is neither in the child's app list nor in today's usage now gets a row on the remote device screen and the Blocks tab, so it can be unlocked.
- Lock state: the Kids phone writes the locks it enforces to the device doc (`lockedApps`); the parent shows that plus pending commands, so expired commands no longer reset it. Older Kids builds fall back to replaying commands.
- The Account screen uses the shared onboarding accessibility disclosure.
- `ChildPhone` is a required `BlockViewModel` parameter; no fake is used as a default in production code.
- Stale milestone comments reworded.
- Lock toggle races: a tap keeps the phone it was made on and reads that phone's locks under the mutex. A sent lock is forgotten once the child's report matches it, the command fails or the phone is unlinked.
- Failed commands on the Blocks tab are shown: a lock or block switch that cannot be sent, or that the server refuses later, gets a toast and the screen returns to the true state. A lock the child has not answered says it applies when the phone is back, as on the remote device screen. A failure to save on this phone also gets a toast.
- The remote device screen shows a "Waiting for {name}'s first sync" card (Apps) and a "No blocks yet" card (Blocks) before the child's first sync.

## Closed as not a bug

- **Unlink leaves `allLocked`:** every unlink path clears the Kids phone's local state only after the parent has deleted the device document, and a write to a deleted document is refused, so no stale flag is left behind. The only way the document survives is when `LinkWatcher` gives up after repeated refused reads, and the same refusal would block the write.
- **`hourly` written but not read:** the parent's linked-devices repository and the Devices screens do read it.
