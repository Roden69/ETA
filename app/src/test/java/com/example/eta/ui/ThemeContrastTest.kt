package com.example.eta.ui

import androidx.compose.ui.graphics.Color
import com.example.eta.ui.theme.ACCENT_PRESETS
import com.example.eta.ui.theme.AppDesign
import com.example.eta.ui.theme.DesignChoice
import com.example.eta.ui.theme.EtaColors
import com.example.eta.ui.theme.accentOfHue
import com.example.eta.ui.theme.colorsOf
import com.example.eta.ui.theme.contrastRatio
import com.example.eta.ui.theme.heroColors
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeContrastTest {
    private fun palettes(): List<Pair<String, EtaColors>> =
        AppDesign.entries.flatMap { design ->
            listOf(false, true).map { dark -> "$design/${if (dark) "night" else "day"}" to colorsOf(design, dark) }
        }

    @Test
    fun `every text role reads at WCAG AA on every ground it is set on`() {
        palettes().forEach { (name, c) ->
            listOf(c.background, c.surface, c.surfaceRaised).forEach { ground ->
                listOf(c.textPrimary, c.textSecondary).forEach { text ->
                    assertTrue("$name: $text on $ground", contrastRatio(text, ground) >= 4.5f)
                }
            }
            // Controls sit on panels: a secondary button label, a field's text.
            assertTrue("$name: text on inset", contrastRatio(c.textPrimary, c.inset) >= 4.5f)
            assertTrue("$name: secondary on inset", contrastRatio(c.textSecondary, c.inset) >= 4.5f)
            // Muted text is the caption colour on panels. The legacy palette is kept as it
            // was and does not meet this; the ETA design is held to it.
            if (name.startsWith("ETA")) {
                assertTrue("$name: muted on raised", contrastRatio(c.textMuted, c.surfaceRaised) >= 4.5f)
            }
        }
    }

    @Test
    fun `the hero reads at WCAG AA, and its accent as a graphic at 3 to 1`() {
        palettes().forEach { (name, c) ->
            assertTrue("$name: onHero", contrastRatio(c.onHero, c.hero) >= 4.5f)
            assertTrue("$name: onHeroMuted", contrastRatio(c.onHeroMuted, c.hero) >= 4.5f)
            assertTrue("$name: heroAccent", contrastRatio(c.heroAccent, c.hero) >= 3f)
        }
    }

    @Test
    fun `any accent a user can pick stays visible on the hero`() {
        val hues = (0 until 360 step 5).map { accentOfHue(it.toFloat()) }
        (ACCENT_PRESETS + hues + Color.Black.hashCode() + Color.White.hashCode()).forEach { argb ->
            AppDesign.entries.forEach { design ->
                listOf(false, true).forEach { dark ->
                    val choice = DesignChoice(design, accent = argb)
                    val hero = choice.colors(systemDark = dark)
                    assertTrue(
                        "$design dark=$dark accent=${argb.toString(16)}",
                        contrastRatio(hero.heroAccent, hero.hero) >= 3f,
                    )
                }
            }
        }
    }

    @Test
    fun `text inside the hero palette is the hero's text, not the page's`() {
        listOf(false, true).forEach { dark ->
            val choice = DesignChoice(AppDesign.ETA)
            val page = choice.colors(systemDark = dark)
            val inside = choice.heroColors(systemDark = dark)
            assertTrue(inside.background == page.hero)
            assertTrue(inside.textPrimary == page.onHero)
            assertTrue(inside.isDark != page.isDark)
            assertTrue(contrastRatio(inside.success, inside.background) >= 4.5f)
            assertTrue(contrastRatio(inside.danger, inside.background) >= 3f)
        }
    }
}
