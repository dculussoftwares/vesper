package com.dculus.vesper.core.ui.components

import android.content.Context
import android.os.Build
import android.os.PowerManager
import androidx.annotation.ArrayRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.dculus.vesper.core.ui.R
import com.dculus.vesper.core.ui.theme.VesperTheme
import java.util.Locale

const val BATTERY_GUIDANCE_SETTINGS_TAG = "battery_guidance_settings"
const val BATTERY_GUIDANCE_GUIDE_TAG = "battery_guidance_guide"

private const val DONT_KILL_MY_APP = "https://dontkillmyapp.com"

// Android API levels where the phone makers' menus changed: Android 11, 12, 13 and 15.
private const val API_R = 30
private const val API_S = 31
private const val API_T = 33
private const val API_V = 35

/** [res] is the step list to show from Android API level [fromSdk] up to the next entry's level. */
private class StepsFrom(
    val fromSdk: Int,
    @ArrayRes val res: Int,
)

private val OPPO_STEPS =
    listOf(StepsFrom(0, R.array.sf_battery_steps_oppo_legacy), StepsFrom(API_T, R.array.sf_battery_steps_oppo))

/**
 * Manufacturer families whose skins kill background apps in their own way. The steps depend on the family and on the
 * Android version ([stepsRes]): the same maker renames and moves these screens from one release to the next.
 */
enum class OemFamily(
    /** dontkillmyapp.com page slug, or null for the site's front page. */
    val guideSlug: String?,
    // Ascending by fromSdk; the first entry starts at 0 so every version has steps.
    private val steps: List<StepsFrom>,
) {
    XIAOMI(
        "xiaomi",
        listOf(StepsFrom(0, R.array.sf_battery_steps_xiaomi_legacy), StepsFrom(API_R, R.array.sf_battery_steps_xiaomi)),
    ),
    OPPO("oppo", OPPO_STEPS),
    VIVO(
        "vivo",
        listOf(StepsFrom(0, R.array.sf_battery_steps_vivo_legacy), StepsFrom(API_R, R.array.sf_battery_steps_vivo)),
    ),
    SAMSUNG(
        "samsung",
        listOf(
            StepsFrom(0, R.array.sf_battery_steps_samsung_legacy),
            StepsFrom(API_S, R.array.sf_battery_steps_samsung_oneui),
            StepsFrom(API_V, R.array.sf_battery_steps_samsung),
        ),
    ),

    // OnePlus moved to the ColorOS code base with Android 12; before that it is OxygenOS.
    ONEPLUS(
        "oneplus",
        listOf(
            StepsFrom(0, R.array.sf_battery_steps_oneplus_oxygen),
            StepsFrom(API_S, R.array.sf_battery_steps_oppo_legacy),
            StepsFrom(API_T, R.array.sf_battery_steps_oppo),
        ),
    ),
    HUAWEI("huawei", listOf(StepsFrom(0, R.array.sf_battery_steps_huawei))),
    MOTOROLA(
        "motorola",
        listOf(
            StepsFrom(0, R.array.sf_battery_steps_motorola_legacy),
            StepsFrom(API_S, R.array.sf_battery_steps_motorola),
        ),
    ),
    TRANSSION("tecno", listOf(StepsFrom(0, R.array.sf_battery_steps_transsion))),
    GOOGLE(
        "google",
        listOf(StepsFrom(0, R.array.sf_battery_steps_google_legacy), StepsFrom(API_S, R.array.sf_battery_steps_google)),
    ),
    SONY("sony", listOf(StepsFrom(0, R.array.sf_battery_steps_sony))),
    ASUS("asus", listOf(StepsFrom(0, R.array.sf_battery_steps_asus))),
    DEFAULT(null, listOf(StepsFrom(0, R.array.sf_battery_steps_default))),
    ;

    val guideUrl: String get() = if (guideSlug == null) DONT_KILL_MY_APP else "$DONT_KILL_MY_APP/$guideSlug"

    /** The step list for this family on Android API level [sdk]; every one is an `sf_battery_steps_*` array. */
    @ArrayRes
    fun stepsRes(sdk: Int = Build.VERSION.SDK_INT): Int = steps.last { sdk >= it.fromSdk }.res

    companion object {
        /** Maps `Build.MANUFACTURER` (any case, null-safe) to a family; sub-brands share their parent's steps. */
        fun fromManufacturer(manufacturer: String?): OemFamily =
            when (manufacturer?.trim()?.lowercase(Locale.ROOT)) {
                "xiaomi", "redmi", "poco" -> XIAOMI

                "oppo", "realme" -> OPPO

                "vivo", "iqoo" -> VIVO

                "samsung" -> SAMSUNG

                "oneplus" -> ONEPLUS

                "huawei", "honor" -> HUAWEI

                "motorola" -> MOTOROLA

                "tecno", "infinix", "itel", "transsion" -> TRANSSION

                // Nothing OS is close to stock Android and has no page of its own on dontkillmyapp.com.
                "google", "nothing" -> GOOGLE

                "sony" -> SONY

                "asus" -> ASUS

                else -> DEFAULT
            }
    }
}

/**
 * OEM-specific steps for keeping Vesper alive in the background, plus a button for the battery optimisation
 * list and a link to dontkillmyapp.com, built from v5 tokens (no container: host it in [BatteryGuidanceSheet]).
 * Navigation is the caller's job: [onOpenBatterySettings] and [onOpenGuide] receive the click (the guide with the
 * URL to open). [appName] defaults to the host app's label, so the steps name "Vesper" or
 * "Vesper Kids" as installed. [sdk] picks the steps for that Android version. [unrestricted] is whether Android already
 * lets the app ignore battery optimisation (null: unknown, nothing shown).
 */
@Composable
fun BatteryGuidance(
    onOpenBatterySettings: () -> Unit,
    onOpenGuide: (url: String) -> Unit,
    modifier: Modifier = Modifier,
    family: OemFamily = OemFamily.fromManufacturer(Build.MANUFACTURER),
    appName: String? = null,
    sdk: Int = Build.VERSION.SDK_INT,
    unrestricted: Boolean? = null,
) {
    val colors = VesperTheme.colors
    val type = VesperTheme.type
    val context = LocalContext.current
    val name =
        remember(context, appName) {
            appName ?: context.applicationInfo.loadLabel(context.packageManager).toString()
        }
    val steps = stringArrayResource(family.stepsRes(sdk)).map { it.format(name) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.sf_battery_title, name), style = type.heading, color = colors.ink)
        Text(stringResource(R.string.sf_battery_intro, name), style = type.body, color = colors.textSecondary)
        when (unrestricted) {
            true -> {
                Text(
                    stringResource(R.string.sf_battery_unrestricted, name),
                    style = type.body,
                    color = colors.green,
                )
            }

            false -> {
                Text(stringResource(R.string.sf_battery_restricted, name), style = type.body, color = colors.ink)
            }

            null -> {
                Unit
            }
        }
        steps.forEachIndexed { index, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${index + 1}", style = type.label.copy(fontWeight = FontWeight.Bold), color = colors.green)
                Text(step, style = type.body, color = colors.ink)
            }
        }
        PillButton(
            text = stringResource(R.string.sf_battery_open_settings),
            onClick = onOpenBatterySettings,
            variant = PillButtonVariant.Primary,
            size = PillButtonSize.Sheet,
            modifier = Modifier.testTag(BATTERY_GUIDANCE_SETTINGS_TAG),
        )
        PillButton(
            text = stringResource(R.string.sf_battery_open_guide),
            onClick = { onOpenGuide(family.guideUrl) },
            variant = PillButtonVariant.Text,
            size = PillButtonSize.Medium,
            modifier = Modifier.testTag(BATTERY_GUIDANCE_GUIDE_TAG),
        )
    }
}

/**
 * Whether Android lets this app ignore battery optimisation, read when the sheet opens and again when the user comes
 * back from Settings (the window regains focus). Null in previews and when the system cannot say.
 */
@Composable
private fun rememberBatteryUnrestricted(visible: Boolean): Boolean? {
    val context = LocalContext.current
    val inspecting = LocalInspectionMode.current
    val focused = LocalWindowInfo.current.isWindowFocused
    return remember(visible, focused, inspecting) {
        if (inspecting || !visible) {
            null
        } else {
            runCatching {
                (context.getSystemService(Context.POWER_SERVICE) as PowerManager)
                    .isIgnoringBatteryOptimizations(context.packageName)
            }.getOrNull()
        }
    }
}

/** [BatteryGuidance] in a v5 bottom sheet; scrolls on short screens and at large font scales. */
@Composable
fun BatteryGuidanceSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenGuide: (url: String) -> Unit,
    modifier: Modifier = Modifier,
    family: OemFamily = OemFamily.fromManufacturer(Build.MANUFACTURER),
    appName: String? = null,
    sdk: Int = Build.VERSION.SDK_INT,
    unrestricted: Boolean? = rememberBatteryUnrestricted(visible),
) {
    VesperTheme {
        V5BottomSheet(visible = visible, onDismiss = onDismiss, modifier = modifier) {
            Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
                BatteryGuidance(
                    onOpenBatterySettings,
                    onOpenGuide,
                    family = family,
                    appName = appName,
                    sdk = sdk,
                    unrestricted = unrestricted,
                )
            }
        }
    }
}

@Preview(widthDp = 360, heightDp = 560)
@Composable
internal fun BatteryGuidancePreview() {
    VesperTheme {
        Column(Modifier.padding(18.dp)) {
            BatteryGuidance(
                onOpenBatterySettings = {},
                onOpenGuide = {},
                family = OemFamily.XIAOMI,
                appName = "Vesper",
            )
        }
    }
}
