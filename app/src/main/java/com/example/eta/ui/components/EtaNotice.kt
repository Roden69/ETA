package com.example.eta.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.dp
import com.example.eta.ui.theme.EtaTheme

/**
 * Something to read before going on: an icon and a sentence on the warning's own
 * colour, thinned onto the sheet.
 *
 * Tone, not outline — and the sentence in ordinary ink: small text in the warning
 * colour on a tint of itself is the hardest combination to read. A notice never
 * blocks anything; [action] is the way to wave it off, where there is one.
 */
@Composable
fun EtaNotice(
    text: String,
    modifier: Modifier = Modifier,
    tone: Color = EtaTheme.colors.warning,
    action: (@Composable () -> Unit)? = null,
) {
    EtaSurface(
        modifier = modifier.fillMaxWidth(),
        color = tone.copy(alpha = 0.14f).compositeOver(EtaTheme.colors.surfaceRaised),
        borderColor = null,
        contentPadding = EtaTheme.spacing.md,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm),
        ) {
            EtaIconImage(icon = EtaIcon.ALERT, color = tone, size = 20.dp)
            EtaText(
                text = text,
                style = EtaTheme.typography.caption,
                color = EtaTheme.colors.textPrimary,
                modifier = Modifier.weight(1f),
            )
            action?.invoke()
        }
    }
}
