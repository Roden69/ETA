package com.example.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.eta.ui.theme.EtaHeroTheme
import com.example.eta.ui.theme.EtaTheme

/**
 * A panel: a raised sheet with rounded corners.
 *
 * Separation comes from tone — the sheet is lighter than the ground by day and
 * by night — and, in a design that wants one, from the palette's `panelEdge`
 * outline. Not from a shadow, which reads poorly on the dark palette and would
 * blur the day planner's dense stacking. A box that carries a state (a warning, a
 * success) passes its colour as [borderColor] and gets an outline of its own.
 */
@Composable
fun EtaSurface(
    modifier: Modifier = Modifier,
    color: Color = EtaTheme.colors.surfaceRaised,
    borderColor: Color? = EtaTheme.colors.panelEdge,
    shape: Shape = EtaTheme.shapes.medium,
    contentPadding: Dp = EtaTheme.spacing.lg,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .background(color = color, shape = shape)
            .then(
                if (borderColor != null && borderColor != Color.Transparent) {
                    Modifier.border(width = 1.dp, color = borderColor, shape = shape)
                } else {
                    Modifier
                },
            )
            .padding(contentPadding),
        content = content,
    )
}

/**
 * The one heavy block of a screen: ink on a light day, paper at night, with the
 * largest radius and the most air.
 *
 * Its content is composed inside [EtaHeroTheme], so plain [EtaText], checkboxes
 * and buttons turn inside out with it. One per screen: two heroes are none.
 */
@Composable
fun EtaHero(
    modifier: Modifier = Modifier,
    contentPadding: Dp = EtaTheme.spacing.xl,
    content: @Composable BoxScope.() -> Unit,
) {
    EtaSurface(
        modifier = modifier,
        color = EtaTheme.colors.hero,
        borderColor = null,
        shape = EtaTheme.shapes.large,
        contentPadding = contentPadding,
    ) {
        EtaHeroTheme { content() }
    }
}
