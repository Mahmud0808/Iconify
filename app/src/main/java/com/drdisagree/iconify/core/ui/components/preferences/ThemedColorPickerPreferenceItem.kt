package com.drdisagree.iconify.core.ui.components.preferences

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.drdisagree.iconify.R
import com.drdisagree.iconify.core.preferences.PrefValue
import com.drdisagree.iconify.core.preferences.PreferenceController
import com.drdisagree.iconify.core.preferences.PreferenceDefinition
import com.drdisagree.iconify.core.preferences.PreferenceType
import com.drdisagree.iconify.core.preferences.resolve
import com.drdisagree.iconify.core.ui.components.others.withHaptic
import com.drdisagree.iconify.data.common.MaterialColorGroup
import com.drdisagree.iconify.data.common.MaterialColorRole
import com.drdisagree.iconify.data.common.MaterialPalette
import com.github.skydoves.colorpicker.compose.AlphaTile
import com.github.yohannestz.iconsax_compose.iconsax.Iconsax
import com.materialkolor.ktx.toHex

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ThemedColorPickerPreferenceItem(
    prefDefinition: PreferenceDefinition,
    prefController: PreferenceController,
    shape: RoundedCornerShape,
    isEnabled: Boolean,
    type: PreferenceType.ThemedColorPicker,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val resources = context.resources
    val darkDefault = (prefDefinition.defaultValue as PrefValue.StringValue).v
    val darkValue by prefController.observe(prefDefinition.key, darkDefault)
    val lightValue by prefController.observe(type.lightKey, type.lightDefault)

    var showDialog by rememberSaveable { mutableStateOf(false) }
    var editingDark by rememberSaveable { mutableStateOf(MaterialPalette.isDark(resources)) }
    var showCustomDialog by rememberSaveable { mutableStateOf(false) }
    var customSessionKey by rememberSaveable { mutableIntStateOf(0) }

    val summary = stringResource(
        R.string.color_variant_summary,
        describeColorValue(lightValue),
        describeColorValue(darkValue)
    )

    PreferenceContainer(
        shape = shape,
        isEnabled = isEnabled,
        modifier = modifier,
        minLine = 2,
        onClick = withHaptic {
            if (isEnabled) {
                editingDark = MaterialPalette.isDark(resources)
                showDialog = true
            }
        }
    ) {
        LeadingIcon(prefDefinition.icon, isEnabled)
        TitleSummaryBlock(prefDefinition.title, summary, isEnabled)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ColorValueSwatch(
                color = MaterialPalette.resolveValue(
                    resources,
                    MaterialPalette.effectiveValue(darkValue, lightValue, dark = false),
                    dark = false
                )
            )
            ColorValueSwatch(
                color = MaterialPalette.resolveValue(resources, darkValue, dark = true)
            )
        }
    }

    val editingKey = if (editingDark) prefDefinition.key else type.lightKey
    val editingValue = if (editingDark) darkValue else lightValue

    if (showDialog) {
        ThemedColorDialog(
            title = prefDefinition.title.resolve(),
            resources = resources,
            editingDark = editingDark,
            value = editingValue,
            allowSystem = type.allowSystem,
            onModeChange = { editingDark = it },
            onDismiss = { showDialog = false },
            onSelect = {
                prefController.setString(editingKey, it)
                showDialog = false
            },
            onCustom = {
                customSessionKey++
                showDialog = false
                showCustomDialog = true
            }
        )
    }

    if (showCustomDialog) {
        val effective = MaterialPalette.effectiveValue(darkValue, lightValue, editingDark)
        val currentColor = MaterialPalette.resolveValue(resources, effective, editingDark)
            ?.let { Color(it).toHex() }
            ?: darkDefault.takeIf { MaterialPalette.isCustom(it) }
            ?: Color.White.toHex()

        ColorPickerDialog(
            currentColor = currentColor,
            showAlphaSlider = type.showAlphaSlider,
            sessionKey = customSessionKey,
            onDismiss = { showCustomDialog = false },
            onSelect = { prefController.setString(editingKey, it) }
        )
    }
}

@Composable
private fun describeColorValue(value: String): String = when {
    value == MaterialPalette.SYSTEM -> stringResource(R.string.color_source_system)
    value == MaterialPalette.INHERIT -> stringResource(R.string.color_source_same_as_dark)
    else -> MaterialPalette.roleOf(value)?.let { stringResource(it.label) } ?: value.uppercase()
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ColorValueSwatch(color: Int?) {
    val swatchShape = MaterialShapes.Cookie9Sided.toShape()
    val outline = MaterialTheme.colorScheme.outline

    if (color == null) {
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(swatchShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .border(1.dp, outline, swatchShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Iconsax.Outline.Magicpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    } else {
        AlphaTile(
            modifier = Modifier
                .size(32.dp)
                .clip(swatchShape)
                .border(1.dp, outline, swatchShape),
            selectedColor = Color(color)
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ThemedColorDialog(
    title: String,
    resources: Resources,
    editingDark: Boolean,
    value: String,
    allowSystem: Boolean,
    onModeChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
    onCustom: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp
        ) {
            Column(modifier = Modifier.padding(vertical = 16.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)
                ) {
                    listOf(false to R.string.color_variant_light, true to R.string.color_variant_dark)
                        .forEachIndexed { index, (dark, label) ->
                            ToggleButton(
                                checked = editingDark == dark,
                                onCheckedChange = { onModeChange(dark) },
                                modifier = Modifier
                                    .weight(1f)
                                    .semantics { role = Role.RadioButton },
                                shapes = if (index == 0) {
                                    ButtonGroupDefaults.connectedLeadingButtonShapes()
                                } else {
                                    ButtonGroupDefaults.connectedTrailingButtonShapes()
                                },
                            ) {
                                Text(text = stringResource(label))
                            }
                        }
                }

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (allowSystem) {
                        ColorSourceTile(
                            label = stringResource(R.string.color_source_system),
                            color = null,
                            selected = value == MaterialPalette.SYSTEM,
                            onClick = { onSelect(MaterialPalette.SYSTEM) }
                        )
                    }

                    if (!editingDark) {
                        ColorSourceTile(
                            label = stringResource(R.string.color_source_same_as_dark),
                            color = null,
                            selected = value == MaterialPalette.INHERIT,
                            onClick = { onSelect(MaterialPalette.INHERIT) }
                        )
                    }

                    val selectedRole = MaterialPalette.roleOf(value)

                    MaterialColorGroup.entries.forEach { group ->
                        Text(
                            text = stringResource(group.label),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 4.dp, top = 8.dp)
                        )

                        MaterialColorRole.entries
                            .filter { it.group == group }
                            .chunked(2)
                            .forEach { pair ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    pair.forEach { role ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            ColorSourceTile(
                                                label = stringResource(role.label),
                                                color = MaterialPalette.resolve(
                                                    resources,
                                                    role,
                                                    editingDark
                                                ),
                                                selected = role == selectedRole,
                                                onClick = { onSelect(MaterialPalette.roleValue(role)) }
                                            )
                                        }
                                    }
                                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 24.dp, end = 24.dp, top = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                ) {
                    OutlinedButton(
                        shapes = ButtonDefaults.shapes(),
                        onClick = withHaptic { onDismiss() }
                    ) { Text(stringResource(android.R.string.cancel)) }
                    Button(
                        shapes = ButtonDefaults.shapes(),
                        onClick = withHaptic { onCustom() }
                    ) { Text(stringResource(R.string.color_source_custom)) }
                }
            }
        }
    }
}

@Composable
private fun ColorSourceTile(
    label: String,
    color: Int?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val tileShape = RoundedCornerShape(16.dp)
    val background = color?.let { Color(it) } ?: MaterialTheme.colorScheme.surfaceContainerHighest
    val content = when {
        color == null -> MaterialTheme.colorScheme.onSurface
        background.luminance() > 0.5f -> Color.Black.copy(alpha = 0.87f)
        else -> Color.White
    }
    val outline = MaterialTheme.colorScheme.onSurface

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(tileShape)
            .background(background)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) outline else outline.copy(alpha = 0.15f),
                shape = tileShape
            )
            .clickable(onClick = withHaptic { onClick() })
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = content,
            modifier = Modifier.weight(1f)
        )
        if (selected) {
            Icon(
                imageVector = Iconsax.Outline.TickCircle,
                contentDescription = null,
                tint = content,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
