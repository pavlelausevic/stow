// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * Raspored čipova od ivice do ivice. Jedino mesto ovog pravila; [JustifiedFlow] ga samo
 * zove, a test ga proverava bez ekrana.
 *
 * Redovi se pune redom dok staje; svaki čip zadržava svoju prirodnu širinu (tekst se
 * nikad ne seče), a ostatak reda se deli jednako, pa svaki red dodiruje obe margine.
 */
object JustifiedRows {

    /** Za svaki red: indeksi čipova i širina svakog. */
    fun layout(natural: List<Int>, maxWidth: Int, spacing: Int): List<List<Pair<Int, Int>>> {
        if (natural.isEmpty() || maxWidth <= 0) return emptyList()
        val rows = mutableListOf<MutableList<Int>>()
        var used = 0
        natural.forEachIndexed { index, width ->
            val w = width.coerceAtMost(maxWidth)
            val current = rows.lastOrNull()
            if (current == null || used + spacing + w > maxWidth) {
                rows += mutableListOf(index)
                used = w
            } else {
                current += index
                used += spacing + w
            }
        }
        return rows.map { row ->
            val widths = row.map { natural[it].coerceAtMost(maxWidth) }
            val free = maxWidth - widths.sum() - spacing * (row.size - 1)
            val share = free / row.size
            val extra = free % row.size
            row.mapIndexed { i, index -> index to widths[i] + share + if (i < extra) 1 else 0 }
        }
    }
}

/** Čipovi u redovima od ivice do ivice, bez sečenja teksta ([JustifiedRows]). */
@Composable
fun JustifiedFlow(
    spacing: Dp,
    rowSpacing: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        val maxWidth = constraints.maxWidth
        val gap = spacing.roundToPx()
        val rowGap = rowSpacing.roundToPx()
        val natural = measurables.map { it.maxIntrinsicWidth(Constraints.Infinity) }
        val rows = JustifiedRows.layout(natural, maxWidth, gap)
        val placed = rows.map { row ->
            row.map { (index, width) -> measurables[index].measure(Constraints.fixedWidth(width)) }
        }
        val heights = placed.map { row -> row.maxOfOrNull { it.height } ?: 0 }
        val height = heights.sum() + rowGap * (placed.size - 1).coerceAtLeast(0)
        layout(maxWidth, height) {
            var y = 0
            placed.forEachIndexed { r, row ->
                var x = 0
                row.forEach { p ->
                    p.placeRelative(x, y)
                    x += p.width + gap
                }
                y += heights[r] + rowGap
            }
        }
    }
}
