import { randomUUID } from "node:crypto";
import { getApps, initializeApp } from "firebase-admin/app";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import type { MulticastMessage } from "firebase-admin/messaging";
import { handleOfflineSweep } from "../src/functions/notifyOffline";
import { handleAlertResolved } from "../src/functions/notifyParentResolved";
import type { NotifyDeps } from "../src/lib/notify";

if (getApps().length === 0) initializeApp({ projectId: "demo-vesper" });
const db = getFirestore();

function fakeMessaging() {
  const sent: Record<string, string>[] = [];
  const deps: NotifyDeps = {
    db: () => db,
    messaging: () => ({
      sendEachForMulticast: (message: MulticastMessage) => {
        sent.push(message.data ?? {});
        return Promise.resolve({
          successCount: message.tokens.length,
          failureCount: 0,
          responses: message.tokens.map(() => ({ success: true, messageId: "m" })),
        });
      },
    }),
  };
  return { deps, sent };
}

async function scene(device: Record<string, unknown> = {}) {
  const parent = `p-${randomUUID()}`;
  const deviceId = randomUUID().replace(/-/g, "").slice(0, 20);
  const user = db.collection("users").doc(parent);
  const ref = user.collection("devices").doc(deviceId);
  await ref.set({ childUid: "c", name: "Maya's phone", ...device });
  await user.collection("fcmTokens").doc("tok").set({ platform: "android" });
  return { parent, deviceId, ref };
}

const open = { kind: "permission_lost", permission: "usage", dismissed: false, resolved: false };

describe("notifyParentResolved", () => {
  it("pushes once the child resolves the alert", async () => {
    const s = await scene();
    const { deps, sent } = fakeMessaging();
    await handleAlertResolved(deps, {
      parentUid: s.parent,
      deviceId: s.deviceId,
      alertId: "a1",
      before: open,
      after: { ...open, resolved: true },
    });
    expect(sent).toEqual([
      { type: "restored", deviceId: s.deviceId, alertId: "a1", device: "Maya's phone", permission: "usage" },
    ]);
  });

  it("says nothing when the parent dismisses or the alert was already resolved", async () => {
    const s = await scene();
    const { deps, sent } = fakeMessaging();
    const event = { parentUid: s.parent, deviceId: s.deviceId, alertId: "a1" };
    await handleAlertResolved(deps, { ...event, before: open, after: { ...open, dismissed: true } });
    const done = { ...open, resolved: true };
    await handleAlertResolved(deps, { ...event, before: done, after: { ...done, dismissed: true } });
    expect(sent).toHaveLength(0);
  });
});

describe("notifyOffline", () => {
  const now = new Date("2030-05-02T12:00:00Z");
  const hoursAgo = (h: number) => Timestamp.fromMillis(now.getTime() - h * 3600_000);

  it("announces a phone silent for a day once, and again after it came back and went silent", async () => {
    const s = await scene({ lastSeen: hoursAgo(25) });
    const { deps, sent } = fakeMessaging();
    await handleOfflineSweep(deps, now);
    await handleOfflineSweep(deps, now);
    expect(sent.filter((m) => m.deviceId === s.deviceId)).toEqual([
      { type: "offline", deviceId: s.deviceId, device: "Maya's phone" },
    ]);
    await s.ref.update({ lastSeen: hoursAgo(30) });
    await handleOfflineSweep(deps, now);
    expect(sent.filter((m) => m.deviceId === s.deviceId)).toHaveLength(2);
  });

  it("goes through every page, and tries again when nothing could be sent", async () => {
    const first = await scene({ lastSeen: hoursAgo(26) });
    const second = await scene({ lastSeen: hoursAgo(27) });
    const unreachable = await scene({ lastSeen: hoursAgo(28) });
    await db.collection("users").doc(unreachable.parent).collection("fcmTokens").doc("tok").delete();
    const { deps, sent } = fakeMessaging();
    await handleOfflineSweep(deps, now, 1);
    const ids = sent.map((m) => m.deviceId);
    expect(ids).toEqual(expect.arrayContaining([first.deviceId, second.deviceId]));
    expect((await unreachable.ref.get()).get("offlineNotifiedFor")).toBeUndefined();
  });

  it("leaves a phone that reported recently or has been silent for days", async () => {
    const recent = await scene({ lastSeen: hoursAgo(2) });
    const old = await scene({ lastSeen: hoursAgo(72) });
    const { deps, sent } = fakeMessaging();
    await handleOfflineSweep(deps, now);
    expect(sent.filter((m) => m.deviceId === recent.deviceId || m.deviceId === old.deviceId)).toHaveLength(0);
  });
});
