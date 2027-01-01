package com.acegears.drifter.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.acegears.drifter.core.common.SavedLook
import com.acegears.drifter.core.common.SavedLooks
import com.acegears.drifter.core.datastore.UserPreferences
import com.acegears.drifter.core.designsystem.ConfirmDialog
import com.acegears.drifter.core.designsystem.DrifterIconButton
import com.acegears.drifter.core.designsystem.DrifterIcons
import com.acegears.drifter.core.designsystem.Spacing
import com.acegears.drifter.core.designsystem.ThemeId

internal fun SettingsList.savedLooks(prefs: UserPreferences, viewModel: SettingsViewModel) {
    val names = prefs.savedLooks.joinToString(" ") { it.name }
    row(
        key = "saved-looks",
        find = "Saved looks theme accent colour corners ambience text size background picture name $names " +
            "Go back to the look Drifter came with first default defaults restore reset",
    ) {
        SavedLooksSection(prefs, viewModel)
    }
}

/**
 * The looks kept under a name: one is taken up by choosing it, and each can be renamed or
 * deleted. The one that is exactly how Drifter looks now is the one marked.
 */
@Composable
private fun SavedLooksSection(prefs: UserPreferences, viewModel: SettingsViewModel) {
    val looks = prefs.savedLooks
    val inUse = SavedLooks.inUse(looks, prefs.look)
    var saving by rememberSaveable { mutableStateOf(false) }
    var renaming by rememberSaveable { mutableIntStateOf(-1) }
    var deleting by rememberSaveable { mutableIntStateOf(-1) }
    var goingBack by rememberSaveable { mutableStateOf(false) }
    // How Drifter looks when nothing has been chosen: what the settings are before any is saved.
    val firstLook = remember { UserPreferences().look }

    Column(modifier = Modifier.fillMaxWidth()) {
        InfoRow(
            title = "Saved looks",
            subtitle = "A look is the theme, accent colour, corners, ambience, text size and background picture together, " +
                "kept under a name to go back to. A look refers to its picture and copies nothing." +
                if (SavedLooks.canAdd(looks)) "" else " ${SavedLooks.MAX_LOOKS} are saved: delete one to save another.",
        )
        looks.forEachIndexed { index, saved ->
            Row(modifier = Modifier.fillMaxWidth().padding(end = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f)) {
                    RadioRow(label = saved.name, selected = index == inUse, enabled = true, onSelect = { viewModel.applyLook(index) })
                }
                DrifterIconButton(DrifterIcons.Edit, "Rename the look ${saved.name}", onClick = { renaming = index })
                DrifterIconButton(DrifterIcons.Delete, "Delete the look ${saved.name}", onClick = { deleting = index })
            }
        }
        TextButton(onClick = { saving = true }, enabled = SavedLooks.canAdd(looks), modifier = Modifier.padding(start = Spacing.sm)) {
            Text("Save the look now in use")
        }
        // Offered only while there is something to go back from.
        TextButton(onClick = { goingBack = true }, enabled = prefs.look != firstLook, modifier = Modifier.padding(start = Spacing.sm)) {
            Text("Go back to the look Drifter came with")
        }
    }

    if (goingBack) {
        ConfirmDialog(
            title = "Go back to the first look?",
            body = "The theme, accent colour, corners, ambience and text size go back to what they were when Drifter was " +
                "installed, and the background picture is taken away (its file is not touched). Saved looks are kept: " +
                "save the look now in use first if you want it back.",
            confirmLabel = "Go back",
            onConfirm = {
                viewModel.restoreFirstLook()
                goingBack = false
            },
            onDismiss = { goingBack = false },
        )
    }

    if (saving) {
        LookNameDialog(
            title = "Save this look",
            initial = SavedLooks.freeName(ThemeId.fromKey(prefs.themeKey).displayName, looks),
            looks = looks,
            own = -1,
            confirmLabel = "Save",
            onConfirm = { name ->
                viewModel.saveLook(name)
                saving = false
            },
            onDismiss = { saving = false },
        )
    }
    looks.getOrNull(renaming)?.let { saved ->
        LookNameDialog(
            title = "Rename this look",
            initial = saved.name,
            looks = looks,
            own = renaming,
            confirmLabel = "Rename",
            onConfirm = { name ->
                viewModel.renameLook(renaming, name)
                renaming = -1
            },
            onDismiss = { renaming = -1 },
        )
    }
    looks.getOrNull(deleting)?.let { saved ->
        ConfirmDialog(
            title = "Delete this look?",
            body = "\"${saved.name}\" is taken off the list of saved looks. How Drifter looks now does not change, and " +
                "the file of its background picture is not touched.",
            confirmLabel = "Delete",
            onConfirm = {
                viewModel.deleteLook(deleting)
                deleting = -1
            },
            onDismiss = { deleting = -1 },
        )
    }
}

/** Asks for a look's name and says, while it is typed, why a name cannot be used. */
@Composable
private fun LookNameDialog(
    title: String,
    initial: String,
    looks: List<SavedLook>,
    own: Int,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(initial) }
    val problem = SavedLooks.nameProblem(name, looks, own)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(SavedLooks.MAX_NAME) },
                    label = { Text("Name of the look") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                // Said only once something was typed: an empty field speaks for itself.
                if (problem != null && name.isNotBlank()) {
                    Text(problem, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(name) }, enabled = problem == null) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
