@file:Suppress("MagicNumber")

package com.dculus.vesper.feature.devices

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dculus.vesper.core.sync.LinkTokens
import com.dculus.vesper.core.ui.components.PillButton
import com.dculus.vesper.core.ui.components.RoundIconButton
import com.dculus.vesper.core.ui.components.V5TextField
import com.dculus.vesper.core.ui.icons.V5Icons
import com.dculus.vesper.core.ui.theme.V5Screen
import com.dculus.vesper.core.ui.theme.VesperTheme
import com.dculus.vesper.core.ui.theme.v5NavigationBarPadding
import com.dculus.vesper.core.ui.theme.v5StatusBarPadding

internal const val LINK_ENTER_FIELD_TAG = "link_enter_field"
internal const val LINK_ENTER_CONTINUE_TAG = "link_enter_continue"

/** Room for the 8 characters with a hyphen and some stray spaces from a paste. */
private const val MAX_INPUT_LENGTH = 16

/** Enter their code. [onCode] gets the normalized link code; anything else shows what a code looks like. */
@Composable
internal fun LinkEnterScreen(
    onBack: () -> Unit,
    onCode: (String) -> Unit,
) {
    var input by rememberSaveable { mutableStateOf("") }
    var invalid by rememberSaveable { mutableStateOf(false) }
    val submit = {
        val code = LinkTokens.normalizeLinkCode(input)
        if (code == null) invalid = true else onCode(code)
    }
    V5Screen(darkContent = false) {
        val colors = VesperTheme.colors
        Column(
            Modifier
                .fillMaxSize()
                .v5StatusBarPadding(extra = 10.dp)
                .v5NavigationBarPadding(extra = 36.dp)
                .padding(horizontal = VesperTheme.spacing.screenOnboarding),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            RoundIconButton(
                icon = V5Icons.back,
                contentDescription = stringResource(R.string.link_back),
                onClick = onBack,
                modifier = Modifier.testTag(LINK_BACK_TAG),
            )
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                LinkTitle(stringResource(R.string.link_enter_title))
                LinkBody(stringResource(R.string.link_enter_body))
                Text(
                    stringResource(R.string.link_enter_label),
                    style = VesperTheme.type.body.copy(fontSize = 14.sp),
                    color = colors.textSecondary,
                    modifier = Modifier.padding(start = 8.dp, top = 4.dp),
                )
                V5TextField(
                    value = input,
                    onValueChange = {
                        // A pasted link or message becomes its code before the length limit could cut it off.
                        input =
                            LinkCodeParser
                                .codeFromInput(it)
                                ?.takeIf { _ -> it.length > MAX_INPUT_LENGTH }
                                ?.let(LinkTokens::formatLinkCode) ?: it.take(MAX_INPUT_LENGTH)
                        invalid = false
                    },
                    placeholder = stringResource(R.string.link_enter_label),
                    error = if (invalid) stringResource(R.string.link_enter_error) else null,
                    keyboardOptions =
                        KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            autoCorrectEnabled = false,
                            imeAction = ImeAction.Done,
                        ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.testTag(LINK_ENTER_FIELD_TAG),
                )
            }
            PillButton(
                text = stringResource(R.string.link_enter_cta),
                onClick = submit,
                modifier = Modifier.fillMaxWidth().testTag(LINK_ENTER_CONTINUE_TAG),
            )
        }
    }
}
