import { onDocumentUpdated } from "firebase-functions/v2/firestore";
import { z } from "zod";
import { cleanLabel, defaultNotifyDeps, pushToParent, type NotifyDeps, type SendResult } from "../lib/notify";

/** The permissions a child phone reports; anything else is shown as a generic "permission". */
const KNOWN_PERMISSIONS = new Set(["accessibility", "usage", "overlay", "notifications"]);
/** A permission flapping more often than this within the window is not announced again (as in notifyParentAlert). */
const MAX_PER_PERMISSION = 3;
const WINDOW_MS = 10 * 60 * 1000;
const WINDOW_READ_LIMIT = 40;

// Only the one change worth a push: a lost permission going from unresolved to resolved.
const resolvedNow = z.object({
  before: z.object({ resolved: z.literal(false) }),
  after: z.object({ kind: z.literal("permission_lost"), resolved: z.literal(true), permission: z.string() }),
});

export interface AlertUpdateEvent {
  parentUid: string;
  deviceId: string;
  alertId: string;
  before: Record<string, unknown> | undefined;
  after: Record<string, unknown> | undefined;
}

/**
 * Pushes "Usage access is back on on {device}" when a child resolves a `permission_lost` alert. Other updates of the
 * document (the parent dismissing it) send nothing.
 */
export async function handleAlertResolved(deps: NotifyDeps, event: AlertUpdateEvent): Promise<SendResult | null> {
  const change = resolvedNow.safeParse({ before: event.before, after: event.after });
  if (!change.success) return null;
  const deviceRef = deps.db().collection("users").doc(event.parentUid).collection("devices").doc(event.deviceId);
  const device = await deviceRef.get();
  if (!device.exists) return null;
  const name = (value: unknown): string => {
    const lower = typeof value === "string" ? value.toLowerCase() : "";
    return KNOWN_PERMISSIONS.has(lower) ? lower : "other";
  };
  const permission = name(change.data.after.permission);
  const recent = await deviceRef
    .collection("alerts")
    .where("resolvedAt", ">=", new Date(Date.now() - WINDOW_MS))
    .limit(WINDOW_READ_LIMIT)
    .get();
  if (recent.docs.filter((d) => name(d.get("permission")) === permission).length > MAX_PER_PERMISSION) return null;
  return pushToParent(deps, "notifyParentResolved", event.parentUid, {
    type: "restored",
    deviceId: event.deviceId,
    alertId: event.alertId,
    device: cleanLabel(device.get("name"), "Your child's phone"),
    permission,
  });
}

/** Event trigger: an `alerts/{alertId}` document changed. Deployed by Terraform (infra/gcp/functions.tf). */
export const notifyParentResolved = onDocumentUpdated(
  { document: "users/{uid}/devices/{deviceId}/alerts/{alertId}", region: "europe-west1" },
  async (event) => {
    const { uid, deviceId, alertId } = event.params;
    await handleAlertResolved(defaultNotifyDeps, {
      parentUid: uid,
      deviceId,
      alertId,
      before: event.data?.before.data(),
      after: event.data?.after.data(),
    });
  },
);
