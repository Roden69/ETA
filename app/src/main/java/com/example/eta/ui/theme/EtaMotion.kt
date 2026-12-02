package com.example.eta.ui.theme

import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

/**
 * The springs the app moves with, so no screen invents its own numbers.
 *
 * Springs rather than tweens: a spring starts from the velocity the finger left
 * it with and has no fixed duration to feel too long or too short. The rule of
 * thumb is that **position and size may overshoot, colour and opacity never do**
 * (a colour that overshoots flashes), so [fade] is critically damped.
 *
 * Motion answers an action — a tap, an opening, a confirmation. Nothing here is
 * for decoration that plays on its own.
 */
object EtaMotion {
    /** A control reacting to a finger: quick, a hint of give. */
    fun <T> press(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium)

    /** Something moving into its place: expanding, sliding, reordering. */
    fun <T> settle(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)

    /** A moment worth a pause: a task checked off, a reward earned. Overshoots visibly. */
    fun <T> celebrate(): FiniteAnimationSpec<T> =
        spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessLow)

    /** Colour and opacity: no overshoot. */
    fun <T> fade(): FiniteAnimationSpec<T> =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
}
