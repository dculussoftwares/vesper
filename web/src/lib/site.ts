// Links and facts used across the site. Keep store ids in sync with applicationId in app/ and kids/build.gradle.kts.
export const PLAY_VESPER = "https://play.google.com/store/apps/details?id=com.dculus.vesper";
export const PLAY_KIDS = "https://play.google.com/store/apps/details?id=com.dculus.vesper.kids";
/**
 * A Play link that tells Play where the install came from. Play Console > Acquisition reports utm_source and
 * utm_campaign, so the button's position goes in utm_campaign (and utm_content); its clicks (OpenPanel
 * `play_cta_clicked`) can then be compared with the installs it brought.
 */
export function playLink(store: string, position: string): string {
  const referrer = `utm_source=vesper.dculus.com&utm_medium=website&utm_campaign=${position}&utm_content=${position}`;
  return `${store}&referrer=${encodeURIComponent(referrer)}`;
}

export const SOURCE = "https://github.com/dculussoftwares/vesper";
export const SITE = "https://vesper.dculus.com";
// Our other open-source Android apps.
export const TEPAL = "https://tepal.dculus.com";
export const LUMEN = "https://lumen.dculus.com";
// Who makes Vesper: the publisher in structured data and the footer. Matches the GitHub org's display name.
export const MAKER = { name: "Dculus", url: "https://dculus.com", github: "https://github.com/dculussoftwares" };
export const CONTACT_EMAIL = "support@dculus.com";
export const ISSUES = "https://github.com/dculussoftwares/vesper/issues";
// minSdk 26 (build-logic ProjectExtensions.kt).
export const MIN_ANDROID = "Android 8.0";

export interface Faq {
  q: string;
  a: string;
}

/**
 * Self-hosted OpenPanel (project `vesper`, client `Website`). The script and API are served first-party from
 * vesper.dculus.com/_e by a Cloudflare Worker (dculus-infra), which strips cookies. OpenPanel's web script sets no
 * cookies, so it needs no consent. The client id is public: it ships to every browser and can only write events.
 */
export const OPENPANEL_API_URL = "/_e";
export const OPENPANEL_SCRIPT_URL = `${OPENPANEL_API_URL}/op1.js`;
export const OPENPANEL_CLIENT_ID = "05c9ec45-24d9-437d-8234-b96290b4da32";

/**
 * Google Analytics (property `Vesper`, web stream), on the live site only (components/GoogleAnalytics.astro). The id
 * is public.
 */
export const GA_MEASUREMENT_ID = "G-XRQYTH704E";
export const ANALYTICS_HOST = "vesper.dculus.com";
