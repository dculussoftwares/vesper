import { Timestamp } from "firebase-admin/firestore";
import { onRequest } from "firebase-functions/v2/https";
import { logInfo } from "../lib/log";
import { cleanLabel, defaultNotifyDeps, pushToParent, type NotifyDeps } from "../lib/notify";

/** The parent app's "Offline for a while" threshold (OFFLINE_ALERT_AFTER). */
const OFFLINE_AFTER_MS = 24 * 60 * 60 * 1000;
/** Only phones that crossed the threshold recently are read; longer silence was announced on an earlier run. */
const LOOK_BACK_MS = 24 * 60 * 60 * 1000;
const PAGE = 500;

/**
 * Tells each parent once per silent stretch that a child's phone has not reported for a day. `offlineNotifiedFor` on
 * the device document remembers the `lastSeen` that was announced; only Functions write it.
 */
export async function handleOfflineSweep(
  deps: NotifyDeps,
  now: Date = new Date(),
  pageSize: number = PAGE,
): Promise<number> {
  const newest = now.getTime() - OFFLINE_AFTER_MS;
  const due = deps
    .db()
    .collectionGroup("devices")
    .where("lastSeen", "<=", Timestamp.fromMillis(newest))
    .where("lastSeen", ">", Timestamp.fromMillis(newest - LOOK_BACK_MS))
    .orderBy("lastSeen");
  let announced = 0;
  let read = 0;
  let page = await due.limit(pageSize).get();
  while (!page.empty) {
    read += page.size;
    for (const device of page.docs) {
      const parentUid = device.ref.parent.parent?.id;
      const lastSeen = device.get("lastSeen") as Timestamp;
      const told = device.get("offlineNotifiedFor") as Timestamp | undefined;
      if (parentUid === undefined || told?.isEqual(lastSeen) === true) continue;
      const result = await pushToParent(deps, "notifyOffline", parentUid, {
        type: "offline",
        deviceId: device.id,
        device: cleanLabel(device.get("name"), "Your child's phone"),
      });
      // Nothing went out (FCM trouble, or no parent phone registered): the next run tries again.
      if (result.sent === 0) continue;
      await device.ref.update({ offlineNotifiedFor: lastSeen });
      announced += 1;
    }
    if (page.size < pageSize) break;
    page = await due.startAfter(page.docs[page.size - 1]).limit(pageSize).get();
  }
  logInfo("offline sweep", { fn: "notifyOffline", outcome: `read=${read} announced=${announced}` });
  return announced;
}

/**
 * Called every hour by Cloud Scheduler with its own identity; Cloud Run refuses everyone else (infra/gcp/functions.tf
 * gives no public invoker).
 */
export const notifyOffline = onRequest({ region: "europe-west1" }, async (_request, response) => {
  await handleOfflineSweep(defaultNotifyDeps);
  response.status(204).end();
});
