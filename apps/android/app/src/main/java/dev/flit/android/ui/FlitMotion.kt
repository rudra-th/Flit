package dev.flit.android.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

// ------------------------------------------------------------------ motion --
/**
 * Springs, not durations, for anything a finger can touch. A spring can be
 * interrupted mid-flight; a tween cannot.
 */
object FlitSpring {
    val snappy = spring<Float>(dampingRatio = 1f, stiffness = 520f)
    val settle = spring<Float>(dampingRatio = 1f, stiffness = 320f)
    val sheet = spring<Float>(dampingRatio = 0.85f, stiffness = 360f)
    val pill = spring<Float>(dampingRatio = 0.78f, stiffness = 560f)
    /** The dock's lifted lens: quick, lightly bouncy, always catchable. */
    val lens = spring<Float>(dampingRatio = 0.9f, stiffness = 900f)
}

object FlitTween {
    val fade = tween<Float>(durationMillis = 180, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
    val progress = tween<Float>(durationMillis = 360, easing = LinearOutSlowInEasing)
    /** A line that closes once, so a result feels drawn rather than flipped. */
    val draw = tween<Float>(durationMillis = 260, easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f))
}
