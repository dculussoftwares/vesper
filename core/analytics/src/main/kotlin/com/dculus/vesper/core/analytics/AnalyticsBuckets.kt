@file:Suppress("MagicNumber") // the bucket edges are the point of this file

package com.dculus.vesper.core.analytics

/** Rounds numbers before they leave the phone, so no event carries an exact count or duration. */
object AnalyticsBuckets {
    /** [n] (minutes, unlocks) rounded to the nearest 5; never negative. */
    fun nearest5(n: Long): Long = if (n <= 0) 0 else ((n + 2) / 5) * 5

    /** A small count as a bucket label: "0", "1", "2", "3-5", "6-10", "11+". */
    fun count(n: Int): String =
        when {
            n <= 0 -> "0"
            n <= 2 -> n.toString()
            n <= 5 -> "3-5"
            n <= 10 -> "6-10"
            else -> "11+"
        }

    /** Days since install as a bucket label: "0", "1", "2-7", "8-30", "31-90", "91+". */
    fun days(days: Long): String =
        when {
            days <= 0 -> "0"
            days == 1L -> "1"
            days <= 7 -> "2-7"
            days <= 30 -> "8-30"
            days <= 90 -> "31-90"
            else -> "91+"
        }
}
