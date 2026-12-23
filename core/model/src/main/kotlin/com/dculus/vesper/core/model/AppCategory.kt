package com.dculus.vesper.core.model

/** A group of apps a block on this phone can cover as a whole, including apps installed later. */
enum class AppCategory { SOCIAL, GAMES, VIDEO }

/** The category of [pkg]: the built-in map of well-known apps first, else what the app [declared] to Android. */
fun appCategory(
    pkg: String,
    declared: AppCategory?,
): AppCategory? = KnownApps.categories[pkg] ?: declared
