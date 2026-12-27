// Guides and comparisons, in the order the guides index and the "Related" lists show them.
export interface Guide {
  href: string;
  title: string;
  summary: string;
  /** Set when the page is not in English. */
  lang?: "hi";
}

/** Pages that exist in more than one language: path per language, for hreflang. English is also x-default. */
export const STUDY_GUIDE = {
  en: "/guides/block-apps-while-studying",
  hi: "/hi/guides/block-apps-while-studying",
};

export const GUIDES: Guide[] = [
  {
    href: "/guides/block-apps-on-android",
    title: "How to block apps on Android",
    summary: "The built-in app timers, where they fall short, and how to set blocks that hold with Vesper.",
  },
  {
    href: STUDY_GUIDE.en,
    title: "Block distracting apps while you study",
    summary: "Exam preparation on Android: what to block, how to do it with Digital Wellbeing or Vesper, and what a blocker can't do.",
  },
  {
    href: STUDY_GUIDE.hi,
    title: "पढ़ाई के समय ध्यान भटकाने वाले ऐप कैसे ब्लॉक करें",
    summary: "Android पर परीक्षा की तैयारी: क्या ब्लॉक करें, Digital Wellbeing या Vesper से कैसे करें। हिंदी में।",
    lang: "hi",
  },
  {
    href: "/guides/accessibility-permission",
    title: "Why app blockers ask for Accessibility",
    summary: "What the permission lets an app see, what Vesper actually asks for, and how to block without it.",
  },
  {
    href: "/guides/app-limits-on-childs-phone",
    title: "How to set app limits on your child's Android phone",
    summary: "Link the two phones, choose the limits and handle requests for more time, with your child able to see it all.",
  },
  {
    href: "/guides/agree-phone-limits-with-your-teen",
    title: "How to agree on phone limits with your teenager",
    summary: "What to talk about before you set any limit, a short agreement to copy, and when to look at it again.",
  },
  {
    href: "/compare/digital-wellbeing",
    title: "Vesper vs Digital Wellbeing",
    summary: "Android's built-in timers and Focus mode next to Vesper's four kinds of block.",
  },
  {
    href: "/compare/family-link",
    title: "Vesper Kids vs Google Family Link",
    summary: "Two free ways to set app limits on a child's Android phone, and how they differ.",
  },
  {
    href: "/compare/opal",
    title: "Vesper vs Opal",
    summary: "A free, open-source Android blocker next to a popular screen-time app with a paid tier.",
  },
];
