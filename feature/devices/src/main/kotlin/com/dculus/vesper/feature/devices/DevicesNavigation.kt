package com.dculus.vesper.feature.devices

import androidx.compose.runtime.Composable
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.dculus.vesper.core.navigation.Devices
import com.dculus.vesper.core.navigation.LinkAdd
import com.dculus.vesper.core.navigation.LinkConfirm
import com.dculus.vesper.core.navigation.LinkScan
import com.dculus.vesper.core.navigation.RemoteDevice

fun NavController.navigateToDevices(navOptions: NavOptions? = null) = navigate(Devices, navOptions)

fun NavController.navigateToLinkAdd(navOptions: NavOptions? = null) = navigate(LinkAdd, navOptions)

fun NavController.navigateToLinkScan(navOptions: NavOptions? = null) = navigate(LinkScan, navOptions)

fun NavController.navigateToLinkConfirm(
    token: String,
    navOptions: NavOptions? = null,
) = navigate(LinkConfirm(token), navOptions)

fun NavController.navigateToRemoteDevice(
    deviceId: String,
    navOptions: NavOptions? = null,
) = navigate(RemoteDevice(deviceId), navOptions)

/** Devices tab: [onLinkPhone] starts linking, [onOpenDevice] opens a child phone. */
fun NavGraphBuilder.devicesScreen(
    onLinkPhone: () -> Unit,
    onOpenDevice: (deviceId: String) -> Unit,
    viewModelProvider: (@Composable () -> DevicesViewModel)? = null,
) {
    composable<Devices> {
        DevicesRoute(onLinkPhone, onOpenDevice, viewModelProvider?.invoke() ?: hiltViewModel())
    }
}

/** "Link a child's phone": [onScan] opens the camera, [onEnterCode] the code field, [onSignIn] without an account. */
fun NavGraphBuilder.linkAddScreen(
    onBack: () -> Unit,
    onScan: () -> Unit,
    onSignIn: () -> Unit,
    viewModelProvider: (@Composable () -> LinkAddViewModel)? = null,
    onEnterCode: () -> Unit = {},
) {
    composable<LinkAdd> {
        LinkAddRoute(onBack, onScan, onEnterCode, onSignIn, viewModelProvider?.invoke() ?: hiltViewModel())
    }
}

/** The QR scanner. [onScan] gets the pairing token of a valid code; [onMessage] shows a toast for a bad one. */
fun NavGraphBuilder.linkScanScreen(
    onBack: () -> Unit,
    onScan: (token: String) -> Unit,
    onMessage: (String) -> Unit,
) {
    composable<LinkScan> { LinkScanRoute(onBack, onScan, onMessage) }
}

/**
 * Confirm link. [onLinked] gets the new phone's id and the "Phone linked" toast text once the child has allowed it;
 * the caller shows the toast and opens the remote device.
 */
fun NavGraphBuilder.linkConfirmScreen(
    onBack: () -> Unit,
    onLinked: (deviceId: String, message: String) -> Unit,
    viewModelProvider: (@Composable () -> LinkConfirmViewModel)? = null,
) {
    composable<LinkConfirm> {
        LinkConfirmRoute(onBack, onLinked, viewModelProvider?.invoke() ?: hiltViewModel())
    }
}

/**
 * A linked child phone, shown with the tab bar. [onNewBlock] opens the block wizard for that phone; [onMessage] shows a
 * toast; [onBack] is called on Back, after an unlink and when the phone is no longer linked.
 */
fun NavGraphBuilder.remoteDeviceScreen(
    onBack: () -> Unit,
    onNewBlock: (deviceId: String) -> Unit,
    onMessage: (String) -> Unit,
    viewModelProvider: (@Composable () -> RemoteDeviceViewModel)? = null,
    familyViewModelProvider: (@Composable () -> FamilyLimitsViewModel)? = null,
) {
    composable<RemoteDevice> {
        RemoteDeviceRoute(
            onBack,
            onNewBlock,
            onMessage,
            viewModelProvider?.invoke() ?: hiltViewModel(),
            familyViewModelProvider?.invoke() ?: hiltViewModel(),
        )
    }
}
