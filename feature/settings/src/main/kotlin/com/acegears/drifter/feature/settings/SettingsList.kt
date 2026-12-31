package com.acegears.drifter.feature.settings

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import com.acegears.drifter.core.common.SettingsFilter
import com.acegears.drifter.core.common.SettingsSearch
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing

/**
 * The settings screen's rows as they are put together, and what a search leaves of them
 * ([SettingsFilter] holds the rules). Every row is handed in with the words it is found
 * by, so a row cannot be on the screen and out of the search's reach. The rows that draw
 * a name and a description take those very words ([switchRow] and its like); a row drawn
 * its own way says its words itself.
 */
internal class SettingsList(typed: String) {
    private val filter = SettingsFilter<LazyListScope.() -> Unit>(typed)

    /** How many settings there are to show; none means the search found nothing. */
    val found: Int get() = filter.found

    fun section(key: String, title: String) {
        filter.section({ item(key = key) { SectionHeader(title) } }, title)
    }

    fun row(key: String, find: String, content: @Composable LazyItemScope.() -> Unit) {
        filter.row({ item(key = key, content = content) }, find)
    }

    /** Rows made from a list: one setting, shown whole when any of its rows is found. */
    fun <T> rows(list: List<T>, key: (T) -> Any, find: (T) -> String, content: @Composable LazyItemScope.(T) -> Unit) {
        if (list.isEmpty()) return
        filter.row({ items(list, key = key, itemContent = content) }, list.joinToString(" ", transform = find))
    }

    /** The rows handed in by [content] are one setting: its name, its choices, a note on it. */
    fun together(find: String = "", content: SettingsList.() -> Unit) {
        val list = this
        filter.together(find) { content(list) }
    }

    /** Hands the rows that are left to the list that draws them. */
    fun into(scope: LazyListScope) {
        filter.rows.forEach { emit -> emit(scope) }
    }
}

internal fun SettingsList.infoRow(key: String, title: String, subtitle: String) =
    row(key, find = "$title $subtitle") { InfoRow(title = title, subtitle = subtitle) }

internal fun SettingsList.switchRow(
    key: String,
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) = row(key, find = "$title $subtitle") {
    SwitchRow(title = title, subtitle = subtitle, checked = checked, onChange = onChange, enabled = enabled)
}

internal fun SettingsList.actionRow(
    key: String,
    title: String,
    subtitle: String,
    actionLabel: String,
    onAction: () -> Unit,
    enabled: Boolean = true,
) = row(key, find = "$title $subtitle") {
    ActionRow(title = title, subtitle = subtitle, actionLabel = actionLabel, onAction = onAction, enabled = enabled)
}

internal fun SettingsList.stepSliderRow(
    key: String,
    title: String,
    value: Int,
    range: IntRange,
    step: Int,
    valueText: (Int) -> String,
    onChange: (Int) -> Unit,
) = row(key, find = title) {
    StepSliderRow(title = title, value = value, range = range, step = step, valueText = valueText, onChange = onChange)
}

/** The field the search is typed into. What is typed stays on this screen: it is not kept or sent anywhere. */
@Composable
internal fun SettingsSearchField(typed: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val keyboard = LocalSoftwareKeyboardController.current
    OutlinedTextField(
        value = typed,
        onValueChange = { onChange(SettingsSearch.tidy(it)) },
        // One short word: the screen's heading says what is searched, and a longer
        // one would not fit a small screen at the largest text size.
        placeholder = { Text("Search") },
        leadingIcon = { Icon(DrifterIcons.Search, contentDescription = null) },
        trailingIcon = {
            if (typed.isNotEmpty()) DrifterIconButton(DrifterIcons.Close, "Clear the search", onClick = { onChange("") })
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs)
            .semantics { contentDescription = "Search settings" },
    )
}
