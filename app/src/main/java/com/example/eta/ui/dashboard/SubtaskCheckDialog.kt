package com.example.eta.ui.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import com.example.eta.domain.model.Subtask
import com.example.eta.ui.components.EtaButton
import com.example.eta.ui.components.EtaButtonStyle
import com.example.eta.ui.components.EtaCheckbox
import com.example.eta.ui.components.EtaDialog
import com.example.eta.ui.components.EtaText
import com.example.eta.ui.components.LocalPointsVisible
import com.example.eta.ui.theme.EtaTheme

/**
 * The steps of a task, to be ticked off before — or after — the task itself.
 *
 * A routine is easy to finish and easy to forget the steps of: the day moves on and
 * the evening finds them all open. Ticking the task off therefore opens this list
 * first, with the steps already ticked shown as such, and "Erledigt" is the tick of
 * the task itself. Without [completing] (the task is done already) it is only a way
 * back to the steps, open for the rest of the day.
 *
 * A tick is written the moment it is made, so every way out of the dialog keeps it;
 * only "Erledigt" touches the task.
 */
@Composable
fun SubtaskCheckDialog(
    name: String,
    steps: List<Subtask>,
    checkedIds: Set<String>,
    completing: Boolean,
    onCheck: (subtaskId: String, checked: Boolean) -> Unit,
    onCheckAll: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val open = steps.count { it.id !in checkedIds }

    EtaDialog(title = "Schritte abhaken", onDismiss = onDismiss) {
        EtaText(
            text = if (completing) {
                "»$name« ist erledigt — und die Schritte? Was jetzt nicht abgehakt wird, " +
                    "fragt der Abendrückblick noch einmal."
            } else {
                "Schritte von »$name«, im Nachhinein."
            },
            style = EtaTheme.typography.body,
            color = EtaTheme.colors.textSecondary,
        )

        Column(verticalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm)) {
            steps.sortedBy { it.position }.forEach { step ->
                val done = step.id in checkedIds
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EtaCheckbox(
                        checked = done,
                        onCheckedChange = { onCheck(step.id, it) },
                    )
                    Spacer(Modifier.width(EtaTheme.spacing.sm))
                    EtaText(
                        text = step.name,
                        style = EtaTheme.typography.body,
                        color = if (done) EtaTheme.colors.textMuted else EtaTheme.colors.textPrimary,
                        textDecoration = if (done) TextDecoration.LineThrough else null,
                    )
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm)) {
            if (open > 0) {
                EtaButton(
                    text = "Alle abhaken",
                    style = if (completing) EtaButtonStyle.Secondary else EtaButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onCheckAll,
                )
            }
            if (completing) {
                EtaButton(
                    text = "Erledigt",
                    style = if (open > 0) EtaButtonStyle.Secondary else EtaButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onConfirm,
                )
                EtaButton(
                    text = "Abbrechen",
                    style = EtaButtonStyle.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDismiss,
                )
                if (LocalPointsVisible.current) {
                    EtaText(
                        text = "Punkte werden erst am Abend verbucht.",
                        style = EtaTheme.typography.caption,
                        color = EtaTheme.colors.textMuted,
                    )
                }
            } else {
                EtaButton(
                    text = "Fertig",
                    style = if (open > 0) EtaButtonStyle.Secondary else EtaButtonStyle.Primary,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onDismiss,
                )
            }
        }
    }
}
