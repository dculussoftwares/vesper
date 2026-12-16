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
export async function handleOfflineSweep(deps: NotifyDeps, now: Date = new Date()): Promise<number> {
  const newest = now.getTime() - OFFLINE_AFTER_MS;
  const devices = await deps
    .db()
    .collectionGroup("devices")
    .where("lastSeen", "<=", Timestamp.fromMillis(newest))
    .where("lastSeen", ">", Timestamp.fromMillis(newest - LOOK_BACK_MS))
    .limit(PAGE)
    .get();
  let announced = 0;
  for (const device of devices.docs) {
    const parentUid = device.ref.parent.parent?.id;
    const lastSeen = device.get("lastSeen") as Timestamp;
    const told = device.get("offlineNotifiedFor") as Timestamp | undefined;
    if (parentUid === undefined || told?.isEqual(lastSeen) === true) continue;
    await device.ref.update({ offlineNotifiedFor: lastSeen });
    await pushToParent(deps, "notifyOffline", parentUid, {
      type: "offline",
      deviceId: device.id,
      device: cleanLabel(device.get("name"), "Your child's phone"),
    });
    announced += 1;
  }
  logInfo("offline sweep", { fn: "notifyOffline", outcome: `read=${devices.size} announced=${announced}` });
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
