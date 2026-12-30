package com.acegears.drifter.feature.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Slider
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.ThemeSpec
import com.acegears.drifter.core.designsystem.label
import com.acegears.drifter.core.model.Folder
import kotlin.math.roundToInt

@Composable
internal fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.xl, bottom = Spacing.sm),
    )
}

@Composable
private fun RowText(title: String, subtitle: String, enabled: Boolean, modifier: Modifier = Modifier) {
    val alpha = if (enabled) 1f else 0.5f
    Column(modifier = modifier) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
            // A setting's name is never shortened: on a small screen at the largest font
            // size two of them ran to a third line (found by LargeTextTest).
        )
        if (subtitle.isNotEmpty()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
            )
        }
    }
}

@Composable
internal fun InfoRow(title: String, subtitle: String) {
    RowText(
        title = title,
        subtitle = subtitle,
        enabled = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    )
}

@Composable
internal fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .heightIn(min = 64.dp)
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        RowText(title, subtitle, enabled, Modifier.weight(1f))
        // The whole row is the toggle; the switch itself is not separately focusable.
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
internal fun RadioRow(label: String, selected: Boolean, enabled: Boolean, onSelect: () -> Unit, subtitle: String = "") {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = Spacing.touchTarget)
            .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        RowText(label, subtitle, enabled)
    }
}

@Composable
internal fun ActionRow(
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    enabled: Boolean = true,
    indent: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = if (indent) Spacing.touchTarget else 64.dp)
            .padding(start = if (indent) Spacing.xxl else Spacing.lg, end = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        RowText(title, subtitle, true, Modifier.weight(1f))
        TextButton(onClick = onAction, enabled = enabled) { Text(actionLabel) }
    }
}

@Composable
internal fun MinDurationRow(seconds: Int, onChange: (Int) -> Unit) {
    // Local while dragging; saved (and the library rescanned) only when the thumb is released.
    var dragging by remember(seconds) { mutableFloatStateOf(seconds.toFloat()) }
    val shown = dragging.roundToInt()
    val summary = if (shown == 0) "Off: every music file is included" else "Leave out files shorter than $shown seconds"
    Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
        RowText("Minimum track length", summary, true)
        Slider(
            value = dragging,
            onValueChange = { dragging = it },
            onValueChangeFinished = { onChange(dragging.roundToInt()) },
            valueRange = 0f..120f,
            steps = 23,
            modifier = Modifier.semantics {
                contentDescription = "Minimum track length"
                stateDescription = summary
            },
        )
    }
}

/** A whole-number slider. The value is saved when the thumb is released. */
@Composable
internal fun StepSliderRow(
    title: String,
    value: Int,
    range: IntRange,
    step: Int,
    valueText: (Int) -> String,
    onChange: (Int) -> Unit,
) {
    var dragging by remember(value) { mutableFloatStateOf(value.toFloat()) }
    val shown = (dragging / step).roundToInt() * step
    Column(modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm)) {
        RowText(title, valueText(shown), true)
        Slider(
            value = dragging,
            onValueChange = { dragging = it },
            // Read at the moment of letting go: a screen reader's "set value" moves and lets go in
            // one step, before this row is drawn again, and `shown` would still be the old value.
            onValueChangeFinished = { onChange((dragging / step).roundToInt() * step) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = (range.last - range.first) / step - 1,
            modifier = Modifier.semantics {
                contentDescription = title
                stateDescription = valueText(shown)
            },
        )
    }
}

/** A miniature of a theme drawn in that theme's own colours, so choosing is a live preview. */
@Composable
internal fun ThemeSwatch(spec: ThemeSpec, selected: Boolean, onSelect: () -> Unit) {
    val shape = RoundedCornerShape(spec.cornerRadiusDp.coerceAtMost(16).dp)
    Column(
        modifier = Modifier
            .width(112.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Surface(
            color = spec.background,
            shape = shape,
            border = BorderStroke(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
            ),
            modifier = Modifier.fillMaxWidth().height(84.dp),
        ) {
            Column(modifier = Modifier.padding(Spacing.sm), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(14.dp).clip(CircleShape).background(spec.accent))
                    Box(Modifier.size(14.dp).clip(CircleShape).background(spec.accentSecondary))
                    if (selected) {
                        Icon(
                            imageVector = DrifterIcons.Check,
                            contentDescription = null,
                            tint = spec.textPrimary,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                Box(Modifier.fillMaxWidth().height(22.dp).clip(shape).background(spec.surfaceRaised)) {
                    Box(
                        Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 6.dp)
                            .width(44.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(spec.textPrimary),
                    )
                }
                Box(Modifier.width(60.dp).height(4.dp).clip(CircleShape).background(spec.textSecondary))
            }
        }
        // A theme's name is Drifter's own text: it wraps at large font sizes instead of
        // being cut (found by LargeTextTest: three names lost their ends at 200 %).
        Text(
            text = spec.id.displayName,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 3,
        )
    }
}

@Composable
internal fun FolderPickerDialog(folders: List<Folder>, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Exclude a folder") },
        text = {
            if (folders.isEmpty()) {
                Text("There are no folders with music in the library to exclude.")
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                    items(folders, key = { it.path }) { folder ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) { onPick(folder.path) }
                                .heightIn(min = Spacing.touchTarget)
                                .padding(vertical = Spacing.sm),
                        ) {
                            Text(folder.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                text = folder.path,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
