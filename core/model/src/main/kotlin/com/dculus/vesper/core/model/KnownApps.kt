package com.dculus.vesper.core.model

/** Prototype app ids mapped to Android package names. */
object KnownApps {
    val packages: Map<String, String> =
        linkedMapOf(
            "instagram" to "com.instagram.android",
            "youtube" to "com.google.android.youtube",
            "reddit" to "com.reddit.frontpage",
            "whatsapp" to "com.whatsapp",
            "chrome" to "com.android.chrome",
            "x" to "com.twitter.android",
            "spotify" to "com.spotify.music",
            "maps" to "com.google.android.apps.maps",
        )

    /**
     * Well-known apps whose category is fixed here, because many declare none (or an unhelpful one). Messaging apps
     * are left to what they declare.
     */
    val categories: Map<String, AppCategory> =
        buildMap {
            listOf(
                "com.instagram.android",
                "com.instagram.lite",
                "com.instagram.barcelona",
                "com.facebook.katana",
                "com.facebook.lite",
                "com.snapchat.android",
                "com.twitter.android",
                "com.reddit.frontpage",
                "com.zhiliaoapp.musically",
                "com.ss.android.ugc.trill",
                "com.pinterest",
                "com.linkedin.android",
                "com.tumblr",
                "com.discord",
                "org.joinmastodon.android",
                "xyz.blueskyweb.app",
                "in.mohalla.sharechat",
            ).forEach { put(it, AppCategory.SOCIAL) }
            listOf(
                "com.google.android.youtube",
                "com.google.android.apps.youtube.kids",
                "com.netflix.mediaclient",
                "com.amazon.avod.thirdpartyclient",
                "com.disney.disneyplus",
                "in.startv.hotstar",
                "com.jio.media.ondemand",
                "com.hulu.plus",
                "com.wbd.stream",
                "tv.twitch.android.app",
                "com.mxtech.videoplayer.ad",
            ).forEach { put(it, AppCategory.VIDEO) }
            listOf(
                "com.roblox.client",
                "com.mojang.minecraftpe",
                "com.pubg.imobile",
                "com.tencent.ig",
                "com.dts.freefireth",
                "com.king.candycrushsaga",
                "com.kiloo.subwaysurf",
                "com.supercell.clashofclans",
                "com.supercell.brawlstars",
                "com.activision.callofduty.shooter",
            ).forEach { put(it, AppCategory.GAMES) }
        }

    /** Prototype ids in the "social media" group. */
    val socialMediaIds: List<String> = listOf("instagram", "reddit", "x", "youtube")

    val socialMedia: Set<String> = socialMediaIds.map { packages.getValue(it) }.toSet()
}

/** Name of an app without a launcher label (not installed): the prototype name, else the package tail. */
fun fallbackAppLabel(pkg: String): String {
    val known =
        KnownApps.packages.entries
            .firstOrNull { it.value == pkg }
            ?.key
    val raw = known ?: pkg.substringAfterLast('.')
    return raw.replaceFirstChar { it.uppercase() }
}
