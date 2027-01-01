package com.acegears.drifter.core.designsystem

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints

/**
 * A row's [name] with its [actions] (a few buttons) beside it where both fit whole, and the
 * actions under the name where they do not: at a large font size or on a narrow screen
 * buttons beside a name leave it a strip a few letters wide. Which it is, is measured, not
 * guessed from the screen or the font: the name gets its one line's full width or the row.
 */
@Composable
fun NameAndActions(
    modifier: Modifier = Modifier,
    name: @Composable () -> Unit,
    actions: @Composable () -> Unit,
) {
    Layout(
        content = {
            Box { name() }
            Box { actions() }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val actionsPlaced = measurables[1].measure(loose)
        val wanted = measurables[0].maxIntrinsicWidth(Constraints.Infinity)
        val beside = !constraints.hasBoundedWidth || wanted + actionsPlaced.width <= constraints.maxWidth
        val forName = when {
            !constraints.hasBoundedWidth -> loose
            beside -> loose.copy(maxWidth = constraints.maxWidth - actionsPlaced.width)
            else -> loose
        }
        val namePlaced = measurables[0].measure(forName)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else namePlaced.width + actionsPlaced.width
        val needed = if (beside) maxOf(namePlaced.height, actionsPlaced.height) else namePlaced.height + actionsPlaced.height
        val height = needed.coerceIn(constraints.minHeight, constraints.maxHeight)
        layout(width, height) {
            if (beside) {
                namePlaced.placeRelative(0, (height - namePlaced.height) / 2)
                actionsPlaced.placeRelative(width - actionsPlaced.width, (height - actionsPlaced.height) / 2)
            } else {
                val top = (height - needed).coerceAtLeast(0) / 2
                namePlaced.placeRelative(0, top)
                actionsPlaced.placeRelative(width - actionsPlaced.width, top + namePlaced.height)
            }
        }
    }
}
