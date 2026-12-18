#!/usr/bin/env node
// Read-only head count for the shared Firebase project. Prints numbers only (no emails, no uids).
//
//   gcloud auth application-default login      # once, as an account with read access
//   GOOGLE_CLOUD_QUOTA_PROJECT=vesper-prod-31275 node scripts/dev/user-counts.mjs [projectId]
//   (the quota project keeps the calls off whichever project your gcloud login defaults to)
//
// How the two apps show up in Firebase:
//   Vesper:      parents sign in with Google or email, so these are Vesper account holders (Vesper works without
//                an account, so installs that never sign in are not counted here; Play has those).
//   Vesper Kids: each phone signs in anonymously. A reinstall or data wipe makes a new anonymous user, so that
//                count is sessions. Linked-device records (users/{uid}/devices/{deviceId}) are the closest to real
//                phones, but a phone that was reinstalled and linked again leaves its old record behind, so this
//                can slightly overcount.
// Set EXCLUDE_EMAILS="a@x.com,b@y.com" to leave your own and test accounts out of the Vesper count.
import { createRequire } from "node:module";

const require = createRequire(new URL("../../firebase/functions/package.json", import.meta.url));
const { initializeApp, applicationDefault } = require("firebase-admin/app");
const { getAuth } = require("firebase-admin/auth");
const { getFirestore } = require("firebase-admin/firestore");

const projectId = process.argv[2] ?? "vesper-prod-31275";
initializeApp({ credential: applicationDefault(), projectId });

const exclude = new Set(
  (process.env.EXCLUDE_EMAILS ?? "")
    .split(",")
    .map((e) => e.trim().toLowerCase())
    .filter(Boolean),
);

let anonymous = 0;
let accounts = 0;
let excluded = 0;
let token;
do {
  const page = await getAuth().listUsers(1000, token);
  for (const user of page.users) {
    if (user.providerData.length === 0) {
      anonymous += 1;
    } else if (user.email && exclude.has(user.email.toLowerCase())) {
      excluded += 1;
    } else {
      accounts += 1;
    }
  }
  token = page.pageToken;
} while (token);

const linked = (await getFirestore().collectionGroup("devices").count().get()).data().count;

console.log(`Project:                           ${projectId}`);
console.log(`Vesper accounts (Google/email):    ${accounts}${excluded ? `  (+${excluded} excluded)` : ""}`);
console.log(`Vesper Kids sessions (anonymous):  ${anonymous}`);
console.log(`Vesper Kids linked-device records: ${linked}`);
