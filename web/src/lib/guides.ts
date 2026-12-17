// Guides and comparisons, in the order the guides index and the "Related" lists show them.
export interface Guide {
  href: string;
  title: string;
  summary: string;
}

export const GUIDES: Guide[] = [
  {
    href: "/guides/block-apps-on-android",
    title: "How to block apps on Android",
    summary: "The built-in app timers, where they fall short, and how to set blocks that hold with Vesper.",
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
