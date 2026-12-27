package com.dculus.vesper.core.update

/**
 * Whether this install must update before its screens can be used: it is older than [minimumVersion] **and** Play can
 * deliver a version that is not. So a wrong minimum (higher than anything released), a Dev or sideloaded build, or a
 * failed check never locks anyone out.
 */
fun updateRequired(
    installedVersion: Long,
    minimumVersion: Long?,
    snapshot: UpdateSnapshot?,
): Boolean {
    if (minimumVersion == null || snapshot == null || installedVersion >= minimumVersion) return false
    val obtainable =
        snapshot.downloaded ||
            snapshot.immediateInProgress ||
            (snapshot.updateAvailable && snapshot.immediateAllowed)
    return obtainable && snapshot.availableVersionCode >= minimumVersion
}
