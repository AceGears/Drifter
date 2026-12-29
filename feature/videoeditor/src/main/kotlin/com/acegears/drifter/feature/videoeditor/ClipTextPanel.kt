package com.acegears.drifter.feature.videoeditor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import com.acegears.drifter.core.common.Clip
import com.acegears.drifter.core.common.ClipText
import com.acegears.drifter.core.designsystem.RangeSlider
import com.acegears.drifter.core.designsystem.Spacing
import kotlin.math.roundToInt

/** The sides of a text that can be changed; one is shown at a time so the picture keeps its room. */
private enum class TextSide(val label: String) { WORDS("Words"), WHEN("When"), WHERE("Where"), LOOK("Look") }

private const val SHORT_NAME = 14

/**
 * The words on a clip: adding them, and for each text its words, when it shows, where it
 * stands and how it looks. What is typed is the user's own and goes nowhere but the project.
 */
@Composable
internal fun TextPanel(
    clip: Clip,
    onAdd: (String) -> String?,
    onChange: (String, (ClipText) -> ClipText) -> Unit,
    onRemove: (String) -> Unit,
    onDone: () -> Unit,
) {
    var chosenId by rememberSaveable(clip.id) { mutableStateOf<String?>(null) }
    var side by rememberSaveable { mutableStateOf(TextSide.WORDS) }
    // Null while new words are being typed; otherwise the text being changed.
    val chosen = clip.texts.firstOrNull { it.id == chosenId }
    val full = clip.texts.size >= ClipText.MAX_PER_CLIP

    Column(modifier = Modifier.padding(horizontal = Spacing.lg)) {
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            clip.texts.forEachIndexed { index, text ->
                FilterChip(
                    selected = text.id == chosen?.id,
                    onClick = { chosenId = text.id },
                    label = { Text(shortName(text.words)) },
                    modifier = Modifier.semantics { contentDescription = "Text ${index + 1} of ${clip.texts.size}: ${text.words}" },
                )
            }
            FilterChip(selected = chosen == null, onClick = { chosenId = null }, label = { Text("New text") }, enabled = !full || chosen != null)
        }

        if (chosen == null) {
            NewWords(
                full = full,
                onAdd = { words ->
                    onAdd(words)?.let { chosenId = it }
                    side = TextSide.WORDS
                },
            )
        } else {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                TextSide.entries.forEach { option ->
                    FilterChip(selected = side == option, onClick = { side = option }, label = { Text(option.label) })
                }
                TextButton(
                    onClick = {
                        onRemove(chosen.id)
                        chosenId = null
                    },
                ) { Text("Remove text") }
            }
            when (side) {
                TextSide.WORDS -> Words(text = chosen, onWords = { words -> onChange(chosen.id) { it.copy(words = words) } })
                TextSide.WHEN -> Shown(clip = clip, text = chosen, onTime = { from, to -> onChange(chosen.id) { it.copy(fromMs = from, toMs = to) } })
                TextSide.WHERE -> Place(text = chosen, onChange = { change -> onChange(chosen.id, change) })
                TextSide.LOOK -> Look(text = chosen, onChange = { change -> onChange(chosen.id, change) })
            }
        }
        PanelEnd(
            text = when {
                chosen == null && full -> "This clip has all the texts it can hold (${ClipText.MAX_PER_CLIP}). Remove one to add another."
                chosen == null -> "A text belongs to its clip: it moves with the clip and ends where the clip is cut."
                else -> "Shown from ${precise(chosen.fromMs)} to ${precise(chosen.toMs)} of this clip."
            },
            onDone = onDone,
        )
    }
}

private fun shortName(words: String): String {
    val line = words.lineSequence().firstOrNull().orEmpty()
    return if (line.length <= SHORT_NAME) line else line.take(SHORT_NAME) + "…"
}

@Composable
private fun NewWords(full: Boolean, onAdd: (String) -> Unit) {
    var draft by rememberSaveable { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it.take(ClipText.MAX_WORDS) },
            label = { Text("Words to show") },
            enabled = !full,
            maxLines = 3,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(
            onClick = {
                onAdd(draft)
                draft = ""
            },
            enabled = !full && draft.isNotBlank(),
        ) { Text("Add text") }
    }
}

@Composable
private fun Words(text: ClipText, onWords: (String) -> Unit) {
    // Typed here and set with the button, so that a sentence is one step to undo, not one per letter.
    var draft by rememberSaveable(text.id, text.words) { mutableStateOf(text.words) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it.take(ClipText.MAX_WORDS) },
            label = { Text("Words") },
            maxLines = 3,
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { onWords(draft) }, enabled = draft.isNotBlank() && draft.trim() != text.words) { Text("Set words") }
    }
}

@Composable
private fun Shown(clip: Clip, text: ClipText, onTime: (Long, Long) -> Unit) {
    val length = clip.durationMs.coerceAtLeast(1).toFloat()
    var held by remember(text.id, text.fromMs, text.toMs) { mutableStateOf<ClosedFloatingPointRange<Float>?>(null) }
    val shown = held ?: (text.fromMs.toFloat()..text.toMs.toFloat())
    Text("Shown from ${precise(shown.start.toLong())} to ${precise(shown.endInclusive.toLong())}", style = MaterialTheme.typography.bodyMedium)
    RangeSlider(
        value = shown,
        onValueChange = { held = it },
        onValueChangeFinished = {
            held?.let { onTime(it.start.toLong(), it.endInclusive.toLong()) }
            held = null
        },
        valueRange = 0f..length,
        modifier = Modifier.semantics {
            contentDescription = "When the text shows"
            stateDescription = "From ${precise(shown.start.toLong())} to ${precise(shown.endInclusive.toLong())}"
        },
    )
    TextButton(onClick = { onTime(0, clip.durationMs) }, enabled = text.fromMs > 0 || text.toMs < clip.durationMs) { Text("Show for the whole clip") }
}

@Composable
private fun Place(text: ClipText, onChange: ((ClipText) -> ClipText) -> Unit) {
    val snap: (Float) -> Float = { (it * 100).roundToInt() / 100f }
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        CommitSlider(
            name = "Across",
            value = text.x,
            range = 0f..1f,
            snap = snap,
            words = ::percent,
            onCommit = { x -> onChange { it.copy(x = x) } },
            modifier = Modifier.weight(1f),
        )
        CommitSlider(
            name = "Down",
            value = text.y,
            range = 0f..1f,
            snap = snap,
            words = ::percent,
            onCommit = { y -> onChange { it.copy(y = y) } },
            modifier = Modifier.weight(1f),
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        TextButton(onClick = { onChange { it.copy(x = 0.5f, y = 0.12f) } }) { Text("Top") }
        TextButton(onClick = { onChange { it.copy(x = 0.5f, y = 0.5f) } }) { Text("Middle") }
        TextButton(onClick = { onChange { it.copy(x = 0.5f, y = ClipText.DEFAULT_Y) } }) { Text("Bottom") }
    }
}

@Composable
private fun Look(text: ClipText, onChange: ((ClipText) -> ClipText) -> Unit) {
    CommitSlider(
        name = "Text size",
        value = text.size,
        range = ClipText.MIN_SIZE..ClipText.MAX_SIZE,
        snap = { (it * 100).roundToInt() / 100f },
        words = { "${percent(it)} of the picture's height" },
        onCommit = { size -> onChange { it.copy(size = size) } },
    )
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        ClipText.COLOURS.forEach { (name, colour) ->
            // The colour is named in words; the chip's own tick says which is chosen.
            FilterChip(selected = text.colour == colour, onClick = { onChange { it.copy(colour = colour) } }, label = { Text(name) })
        }
    }
}
