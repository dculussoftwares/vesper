# Community posts (drafts)

Drafts only: nothing here has been posted. Post as the developer. Add no numbers, quotes or reviews. Facts below are
for `main` at `b182eebc`, so post after that release is live on Play.

## What the app includes

From the Gradle build files (`core/*`, `feature/*`, `app`, `kids`); the built APK was not inspected.

| Proprietary or Google-dependent library | Vesper | Vesper Kids |
|---|---|---|
| Firebase Analytics (brings Google Play services measurement); off until the person opts in | Yes | No |
| Firebase Auth, Firestore, Cloud Functions, Cloud Messaging | Yes | Yes |
| Firebase App Check with Play Integrity (release builds) | Yes | Yes |
| Google sign-in (`credentials-play-services-auth`, `googleid`) | Yes | Yes |
| Play in-app update (`app-update-ktx`) | Yes | Yes |
| Google ML Kit barcode scanning (`play-services-mlkit-barcode-scanning`) | Yes | No |

Vesper also has its own opt-in stats and crash reports, sent to a self-hosted OpenPanel server.

## F-Droid and IzzyOnDroid: does Vesper qualify today?

**No, neither.** Checked on 2026-12-27.

**F-Droid** ([inclusion policy](https://f-droid.org/en/docs/Inclusion_Policy/),
[anti-features](https://f-droid.org/en/docs/Anti-Features/)):

- Google Play services, Firebase and proprietary analytics are "strictly forbidden". Needed: a build flavour with
  none of the libraries above. That means no account, no family linking and no push in that flavour, so only a
  standalone Vesper is realistic; Vesper Kids cannot work without them.
- "Actively developed for at least 6 months in public", unless it has proven users (or another listed exception).
  The repository dates from 2026-10-06, so 6 months is about 2027-04-06.
- The opt-in stats would probably be labelled "Tracking" (it applies "even when it can be turned off"), unless the
  flavour leaves them out.
- F-Droid builds from source: the flavour needs tagged releases that build with free tools only. Fastlane metadata in
  the repository is the usual way to supply the description
  ([quick start](https://f-droid.org/en/docs/Submitting_to_F-Droid_Quick_Start_Guide/)).

**IzzyOnDroid** ([inclusion policy](https://izzyondroid.org/docs/general/AppInclusionPolicy/)):

- **AI policy: "Vibe-coded apps will be rejected"**, and the code "should be free of" LLM output. Most commits on
  `main` carry an AI co-author trailer (274 of 295 at `b182eebc`). This rules Vesper out whatever else changes. Do
  not send a request that leaves this out.
- No trackers (analytics or ads); apps aimed at children must have no tracking services at all.
- Signed release APKs attached to tagged releases (ours attach AABs only), about 30 MB at most.
- Fastlane metadata in the repository: descriptions, icon, screenshots (there is none).

## IzzyOnDroid request for packaging

**Do not send today:** Vesper does not meet the policy (see above). Kept in case the policy changes. It would go to
<https://codeberg.org/IzzyOnDroid/repodata/issues>, using their template.

> **Request for packaging: Vesper (app blocker)**
>
> I am the developer of Vesper and would like to ask whether it can be listed.
>
> - Source: https://github.com/dculussoftwares/vesper (GPL-3.0)
> - Package: `com.dculus.vesper`
> - What it does: blocks distracting apps with time limits, schedules, breaks and a pause before opening.
> - Website: https://vesper.dculus.com
>
> Please note before you spend time on it: much of the code is written with AI coding assistants. The current Google
> Play build also includes Firebase, Google Play services libraries and Google ML Kit. I understand that your policy
> rules these out. If there is a way it could still be considered, tell me what you would need.

## AlternativeTo

**Name:** Vesper: App Blocker

**Short description:**

<!-- alt:short -->
```text
Open-source (GPL-3.0) Android app blocker with time limits, schedules, breaks and an optional companion for parents.
```

**Long description:**

> Vesper is an Android app that blocks distracting apps with rules you choose: a daily or hourly time limit, use then
> lock, blocked hours, block now, and a short pause before an app opens. You can group Social, Games and Video, keep
> chosen apps always open, make a block harder to undo with strict mode, and see screen time with weekly reports.
>
> An optional companion app, Vesper Kids, lets a parent set limits on a child's phone. It is visible to the child.
>
> No account is needed to use Vesper on your own phone. There are no ads. Anonymous stats and crash reports are
> opt-in. The source is public under GPL-3.0; the app uses Firebase and Google Play services libraries.
>
> Available in English, Spanish, Portuguese (Brazil), Hindi and Indonesian. I am the developer.

**Tags:** app-blocker, screen-time, focus, digital-wellbeing, parental-control, productivity

**Alternative to:** AppBlock, Opal, ScreenZen

**Platform:** Android. **License:** Open Source, GPL-3.0, free.

**Links:** https://vesper.dculus.com · https://github.com/dculussoftwares/vesper ·
https://play.google.com/store/apps/details?id=com.dculus.vesper

## Reddit

For an open-source Android community such as r/fossdroid or r/opensource. Read that community's rules on
self-promotion and AI-assisted projects first (not checked), and use its developer flair if it has one.

**Title:** I made a GPL-3.0 Android app blocker (Vesper), and I would like feedback

> I am the developer of Vesper, an Android app blocker under GPL-3.0.
>
> What it does:
> - Time limits, use then lock, blocked hours, block now, and a pause before an app opens
> - Block Social, Games or Video as a group
> - Strict mode, with an emergency unlock
> - Works with or without the Accessibility service
> - Screen time and weekly reports, a home screen widget and a Quick Settings tile
> - Optional companion app for parents, which the child can see
>
> Things you should know before installing:
> - It is on Google Play, not on F-Droid. It does not qualify today.
> - It includes proprietary parts: Firebase (accounts, family linking, push, and analytics in the main app), Google
>   Play services, Play in-app update and ML Kit for QR scanning.
> - Stats and crash reports are off unless you say yes. No ads.
> - Much of the code is written with AI coding assistants.
>
> Source: https://github.com/dculussoftwares/vesper
> Play: https://play.google.com/store/apps/details?id=com.dculus.vesper
>
> I would especially like to hear about blocking that fails on your phone (please say which phone and Android
> version) and mistakes in the Spanish, Portuguese, Hindi or Indonesian text.
