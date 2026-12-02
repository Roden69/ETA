package com.example.eta.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.eta.ui.theme.EtaMotion
import com.example.eta.ui.theme.EtaTheme
import com.example.eta.ui.theme.TabStyle

/** One destination in the bar. */
data class EtaTabItem(
    val id: String,
    val label: String,
    /** Drawn where the style asks for icons; null is a destination without one. */
    val icon: EtaIcon? = null,
)

/** More destinations than this and the bar keeps the [pinned] ones and a "Mehr" slot. */
private const val MAX_SLOTS = 5

/**
 * The bottom tab bar, drawn by hand like everything else here.
 *
 * Up to five destinations sit in the bar, each in an equal share of the width, so
 * nothing scrolls and nothing hides. With more, the bar keeps four — [pinned], in
 * that order — and a fifth slot, "Mehr", opens a sheet with the rest. When the
 * open destination is one of those, the slot wears its icon and name instead, so
 * the bar still says where you are.
 *
 * The open destination sits in a pill of the accent's wash behind its icon; icon
 * and name by default ([TabStyle.DEFAULT]), names only or icons only through the
 * Navigation page of the settings. Where a destination has no icon it keeps its
 * name whatever the style says.
 */
@Composable
fun EtaTabBar(
    items: List<EtaTabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Icons and names (the default), names only, or icons only — the Navigation page of the settings. */
    style: TabStyle = TabStyle.DEFAULT,
    /** The ids that keep a slot in the bar when there are too many for it, most important first. */
    pinned: List<String> = emptyList(),
) {
    val haptics = EtaTheme.haptics
    val overflowing = items.size > MAX_SLOTS
    val inBar = if (overflowing) {
        (pinned.mapNotNull { id -> items.firstOrNull { it.id == id } } + items)
            .distinct()
            .take(MAX_SLOTS - 1)
    } else {
        items
    }
    val inSheet = items - inBar.toSet()
    var sheetOpen by remember { mutableStateOf(false) }
    val selectedInSheet = inSheet.firstOrNull { it.id == selectedId }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(EtaTheme.colors.panelEdge),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(EtaTheme.colors.surfaceRaised)
                .navigationBarsPadding()
                .padding(horizontal = EtaTheme.spacing.xs, vertical = EtaTheme.spacing.xs),
        ) {
            inBar.forEach { item ->
                EtaTab(
                    item = item,
                    selected = item.id == selectedId,
                    style = style,
                    onClick = {
                        if (item.id != selectedId) haptics.tick()
                        onSelect(item.id)
                    },
                    modifier = Modifier.weight(1f),
                )
            }
            if (overflowing) {
                EtaTab(
                    item = selectedInSheet ?: EtaTabItem("more", "Mehr", EtaIcon.MORE),
                    selected = selectedInSheet != null,
                    style = style,
                    onClick = {
                        haptics.tick()
                        sheetOpen = true
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (sheetOpen) {
        MoreSheet(
            items = inSheet,
            selectedId = selectedId,
            onSelect = {
                sheetOpen = false
                onSelect(it)
            },
            onDismiss = { sheetOpen = false },
        )
    }
}

@Composable
private fun EtaTab(
    item: EtaTabItem,
    selected: Boolean,
    style: TabStyle,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val icon = item.icon?.takeIf { style.showsIcon }
    // A destination without an icon keeps its name, whatever the style says.
    val named = style.showsName || icon == null
    val tint = if (selected) EtaTheme.colors.accent else EtaTheme.colors.textSecondary
    val pill by animateColorAsState(
        targetValue = if (selected) EtaTheme.colors.accentSoft else Color.Transparent,
        animationSpec = EtaMotion.fade(),
        label = "tabPill",
    )

    Column(
        modifier = modifier
            .clickable(interactionSource = interactionSource, indication = null, onClick = onClick)
            // An icon alone says nothing to a screen reader; its name does.
            .semantics { if (!named) contentDescription = item.label }
            .padding(vertical = EtaTheme.spacing.xs),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .height(30.dp)
                .background(pill, EtaTheme.shapes.pill)
                .padding(horizontal = if (icon != null) 18.dp else 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (icon != null) {
                EtaIconImage(icon = icon, color = tint, size = 22.dp)
            } else {
                EtaText(
                    text = item.label,
                    style = EtaTheme.typography.label,
                    color = tint,
                    maxLines = 1,
                )
            }
        }
        if (icon != null && named) {
            Spacer(Modifier.height(2.dp))
            EtaText(
                text = item.label,
                style = EtaTheme.typography.caption.copy(
                    // Eleven points so "Belohn-o-mat" and "Erinnerungen" keep a gap on a
                    // 360 dp phone, where five slots are 72 dp wide.
                    fontSize = 11.sp,
                    letterSpacing = 0.sp,
                    fontWeight = if (selected) {
                        androidx.compose.ui.text.font.FontWeight.SemiBold
                    } else {
                        androidx.compose.ui.text.font.FontWeight.Medium
                    },
                ),
                color = tint,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

/** The destinations that did not fit the bar, two to a row. */
@Composable
private fun MoreSheet(
    items: List<EtaTabItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    // Swallows the tap, so only the scrim around the sheet dismisses.
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .background(
                        EtaTheme.colors.surfaceRaised,
                        androidx.compose.foundation.shape.RoundedCornerShape(
                            topStart = 30.dp,
                            topEnd = 30.dp,
                        ),
                    )
                    .navigationBarsPadding()
                    .padding(EtaTheme.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm),
            ) {
                EtaText(text = "Mehr", style = EtaTheme.typography.title)
                Spacer(Modifier.height(EtaTheme.spacing.xs))
                items.chunked(2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(EtaTheme.spacing.sm)) {
                        row.forEach { item ->
                            SheetCell(
                                item = item,
                                selected = item.id == selectedId,
                                onClick = { onSelect(item.id) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        // An odd one out keeps its column instead of stretching across.
                        if (row.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetCell(
    item: EtaTabItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tint = if (selected) EtaTheme.colors.accent else EtaTheme.colors.textPrimary
    Row(
        modifier = modifier
            .background(
                if (selected) EtaTheme.colors.accentSoft else EtaTheme.colors.inset,
                EtaTheme.shapes.medium,
            )
            .border(1.dp, EtaTheme.colors.panelEdge, EtaTheme.shapes.medium)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = EtaTheme.spacing.md, vertical = EtaTheme.spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item.icon?.let {
            EtaIconImage(icon = it, color = tint, modifier = Modifier.size(22.dp), size = 22.dp)
            Spacer(Modifier.width(EtaTheme.spacing.sm))
        }
        EtaText(
            text = item.label,
            style = EtaTheme.typography.bodyStrong,
            color = tint,
            maxLines = 1,
        )
    }
}
