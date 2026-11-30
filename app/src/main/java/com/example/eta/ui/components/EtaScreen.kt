package com.example.eta.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import com.example.eta.ui.theme.EtaTheme
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Screen root, replacing Material's Scaffold.
 *
 * Paints the themed background and keeps content clear of the system bars, which
 * matters because the app draws edge to edge. The keyboard counts as well: the
 * window does not shrink for it, so a scrolling screen would reach under it and a
 * focused field scrolled "into view" would stay hidden behind it.
 */
@Composable
fun EtaScreen(
    modifier: Modifier = Modifier,
    /**
     * False when something else already sits over the navigation bar — the tab
     * bar does, and insetting twice would leave a gap above it.
     */
    bottomInset: Boolean = true,
    content: @Composable BoxScope.() -> Unit,
) {
    val density = LocalDensity.current
    val windowHeight = LocalWindowInfo.current.containerSize.height
    // Pixels between the bottom of this screen and the bottom of the window: the tab
    // bar, when one sits below. The keyboard's inset is measured from the window's
    // bottom, so only the part of it that reaches up into this screen is padding.
    var gapBelow by remember { mutableIntStateOf(0) }
    val keyboard = WindowInsets.ime.getBottom(density)
    val navigation = if (bottomInset) WindowInsets.navigationBars.getBottom(density) else 0
    val bottomPadding = with(density) { max(navigation, keyboard - gapBelow).coerceAtLeast(0).toDp() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EtaTheme.colors.background)
            .statusBarsPadding()
            .onGloballyPositioned { gapBelow = windowHeight - (it.positionInRoot().y + it.size.height).roundToInt() }
            .padding(bottom = bottomPadding),
        content = content,
    )
}
