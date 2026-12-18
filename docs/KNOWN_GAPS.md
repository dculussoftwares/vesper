# Known gaps: child phone sync

From the December 2026 review of the parent/child flows. Fixed items are listed at the end; the rest wait for a decision.

## Open

| Gap | Where | Effect | Suggested fix | Waiting for |
|---|---|---|---|---|
| Time zones | `ChildPhone`, `RemoteDeviceViewModel` (`isAroundToday`) | Child usage is compared with the parent's date; different zones can show 0 around midnight | The child reports its UTC offset (`utcOffsetMins` on the device doc, new rule needed); every parent screen computes the child's date from it and compares strictly. Inject a `Clock` instead of `LocalDate.now()` | Privacy call: the parent would receive the child's UTC offset (privacy policy, Play Data safety). Decide how older Kids builds behave |
| Yesterday shown as today | `RemoteDeviceViewModel` usage flow | With no use today, the parent can show yesterday's total as today's | Same fix as the time-zone gap (strict date match) | Same decision |
| No empty state before first sync | `RemoteDeviceScreen` Blocks and Apps sections | Sections render blank | Apps: "Waiting for {name}'s first sync" and a line saying apps and screen time appear once Vesper Kids is online. Blocks: "No blocks yet" | Approval of the copy (design copy is final) |
| Lock toggle races | `BlockViewModel.toggleAppLock` (child branch) | A toggle queued across a target switch can read another child's state; `sentLocks` can outlive a state reversal | Capture the child's lock state under the mutex and drop `sentLocks` once the child's report matches | Nothing; small |
| Rejected lock command is only logged | `ChildPhone.setLocked` | A server-rejected lock command is not shown to the parent | Surface a toast | Copy |
| Old commands are never pruned | `commands` collection | Grows forever (parents now read the child's reported locks, so pruning is safe) | TTL policy in `infra/gcp/firestore.tf` | Infra change plus rules review |
| `utcOffsetMins` not yet allowed by rules | `firebase/firestore.rules` | Needed by the time-zone fix | Add next to `lockedApps` | Same privacy call |

## Fixed

- A locked app that is neither in the child's app list nor in today's usage now gets a row on the remote device screen and the Blocks tab, so it can be unlocked.
- Lock state: the Kids phone writes the locks it enforces to the device doc (`lockedApps`); the parent shows that plus pending commands, so expired commands no longer reset it. Older Kids builds fall back to replaying commands.
- The Account screen uses the shared onboarding accessibility disclosure.
- `ChildPhone` is a required `BlockViewModel` parameter; no fake is used as a default in production code.
- Stale milestone comments reworded.

## Closed as not a bug

- **Unlink leaves `allLocked`:** every unlink path clears the Kids phone's local state only after the parent has deleted the device document, and a write to a deleted document is refused, so no stale flag is left behind. The only way the document survives is when `LinkWatcher` gives up after repeated refused reads, and the same refusal would block the write.
- **`hourly` written but not read:** the parent's linked-devices repository and the Devices screens do read it.
