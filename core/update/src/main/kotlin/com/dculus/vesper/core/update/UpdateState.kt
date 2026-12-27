package com.dculus.vesper.core.update

/** What the in-app update sheet shows. */
enum class UpdateUi { NONE, AVAILABLE, DOWNLOADING, DOWNLOADED }

/** The parts of Play's answer that decide the sheet, kept free of Play types so the rule can be tested. */
data class UpdateSnapshot(
    val updateAvailable: Boolean,
    val flexibleAllowed: Boolean,
    val downloading: Boolean,
    val downloaded: Boolean,
    val availableVersionCode: Int,
    val immediateAllowed: Boolean = false,
    /** An immediate update the person started is unfinished. */
    val immediateInProgress: Boolean = false,
)

/**
 * The sheet to show for [snapshot]. A downloaded update always wins, so a person who left mid-install is asked to
 * restart. A version already declined in this session ([dismissedVersion]) is not offered again.
 */
fun updateUi(
    snapshot: UpdateSnapshot,
    dismissedVersion: Int?,
): UpdateUi =
    when {
        snapshot.downloaded -> UpdateUi.DOWNLOADED
        snapshot.downloading -> UpdateUi.DOWNLOADING
        !snapshot.updateAvailable || !snapshot.flexibleAllowed -> UpdateUi.NONE
        snapshot.availableVersionCode == dismissedVersion -> UpdateUi.NONE
        else -> UpdateUi.AVAILABLE
    }
