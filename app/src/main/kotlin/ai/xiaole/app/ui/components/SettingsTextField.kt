package ai.xiaole.app.ui.components

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import ai.xiaole.app.R
import ai.xiaole.app.ui.design.Lumen
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.basic.TextFieldDefaults
import top.yukonga.miuix.kmp.squircle.squircleBackground
import top.yukonga.miuix.kmp.squircle.squircleBorder

@Composable
internal fun SettingsTextField(
    label: String,
    value: String,
    secret: Boolean = false,
    singleLine: Boolean = true,
    enabled: Boolean = true,
    inputTransformation: InputTransformation? = if (singleLine) TrimWhitespace else null,
    onChange: (String) -> Unit,
) {
    var visible by rememberSaveable(label) { mutableStateOf(false) }
    val fieldState = rememberDraftTextFieldState(value, onChange)
    if (secret) {
        SecureTextField(
            state = fieldState,
            inputTransformation = inputTransformation,
            label = label,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
            visible = visible,
            trailingIcon = {
                IconButton(onClick = { visible = !visible }) {
                    Icon(
                        imageVector = if (visible) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                        contentDescription = stringResource(
                            if (visible) R.string.page_hide_bb0e7e else R.string.page_show_71b677,
                        ),
                    )
                }
            },
        )
    } else {
        OutlinedFormField(
            state = fieldState,
            inputTransformation = inputTransformation,
            label = label,
            lineLimits = if (singleLine) TextFieldLineLimits.SingleLine else TextFieldLineLimits.Default,
            enabled = enabled,
        )
    }
}

@Composable
internal fun OutlinedFormField(
    state: TextFieldState,
    label: String,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    lineLimits: TextFieldLineLimits = TextFieldLineLimits.SingleLine,
    inputTransformation: InputTransformation? = null,
    useLabelAsPlaceholder: Boolean = false,
) {
    val colors = Lumen.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shapeRadius = TextFieldDefaults.CornerRadius
    TextField(
        state = state,
        lineLimits = lineLimits,
        inputTransformation = inputTransformation,
        label = label,
        useLabelAsPlaceholder = useLabelAsPlaceholder,
        enabled = enabled,
        colors = TextFieldDefaults.textFieldColors(
            backgroundColor = Color.Transparent,
            labelColor = colors.label2,
            borderColor = Color.Transparent,
        ),
        interactionSource = interaction,
        modifier = modifier.fillMaxWidth()
            .squircleBackground(colors.fill1.compositeOver(colors.surfaceSolid), cornerRadius = shapeRadius)
            .squircleBorder(
                width = if (focused) 2.dp else 1.dp,
                color = if (focused) Lumen.identityContent else colors.controlOutline,
                cornerRadius = shapeRadius,
            ),
    )
}
