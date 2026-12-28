// SPDX-License-Identifier: Apache-2.0
package rs.lausevic.stow.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import rs.lausevic.stow.R
import rs.lausevic.stow.ui.theme.StowShapes
import rs.lausevic.stow.ui.theme.StowTheme

/** Jedno dugme dijaloga izbora. */
data class Choice(val label: String, val style: ButtonStyle, val onClick: () -> Unit)

/**
 * Pitanje sa konkretnim izborima, svaki kao dugme preko cele širine. Jedini dijalog u
 * aplikaciji: potvrde, nesačuvane izmene, "dodati i u katalog?".
 *
 * Dodir van dijaloga i Nazad znače [onDismiss] (najbezbedniji izbor, obično "Nastavi").
 */
@Composable
fun ChoiceDialog(
    title: String,
    body: String? = null,
    choices: List<Choice>,
    onDismiss: () -> Unit,
) {
    val c = StowTheme.state
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(StowShapes.panel)
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, c.line, StowShapes.panel)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            if (body != null) {
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.ink2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                )
            }
            choices.forEach { choice ->
                StowButton(
                    text = choice.label,
                    onClick = choice.onClick,
                    style = choice.style,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

/**
 * Napuštanje izmenjenog unosa: Sačuvaj / Odbaci / Nastavi sa izmenom. Isti dijalog za
 * Nazad, dodir van lista i dugme za povratak. Bez [onSave] (unos još ne može da se
 * sačuva) ostaju samo Odbaci i Nastavi.
 */
@Composable
fun UnsavedChangesDialog(
    onSave: (() -> Unit)?,
    onDiscard: () -> Unit,
    onKeepEditing: () -> Unit,
    title: String = stringResource(R.string.unsaved_title),
    body: String? = if (onSave == null) stringResource(R.string.unsaved_body_cannot_save) else null,
) {
    ChoiceDialog(
        title = title,
        body = body,
        choices = buildList {
            if (onSave != null) add(Choice(stringResource(R.string.unsaved_save), ButtonStyle.INK, onSave))
            add(Choice(stringResource(R.string.unsaved_discard), ButtonStyle.GHOST, onDiscard))
            add(Choice(stringResource(R.string.unsaved_keep), ButtonStyle.GHOST, onKeepEditing))
        },
        onDismiss = onKeepEditing,
    )
}
