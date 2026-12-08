package dev.flit.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

// ------------------------------------------------------------------ glyphs --
@Composable
internal fun Dot(color: Color) {
    Box(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .size(3.dp)
            .background(color, CircleShape),
    )
}

// Glyphs. Each is a dozen lines of Canvas: the app needs a handful of marks
// and an icon artifact would add a dependency and a megabyte for the result.

internal enum class ChevronDirection { Down, Right }

@Composable
internal fun DeviceGlyph(kind: String, tint: Color) {
    Canvas(Modifier.size(26.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height

        if (kind == "phone") {
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.30f, h * 0.03f),
                size = Size(w * 0.40f, h * 0.94f),
                cornerRadius = CornerRadius(w * 0.11f),
                style = Stroke(stroke),
            )
            drawCircle(
                color = tint,
                radius = stroke * 0.85f,
                center = Offset(w * 0.50f, h * 0.85f),
            )
        } else {
            // A laptop: a screen with a base, and the base is the line that
            // makes it read as one rather than as a monitor.
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.12f, h * 0.10f),
                size = Size(w * 0.76f, h * 0.58f),
                cornerRadius = CornerRadius(w * 0.06f),
                style = Stroke(stroke),
            )
            drawLine(
                color = tint,
                start = Offset(w * 0.02f, h * 0.82f),
                end = Offset(w * 0.98f, h * 0.82f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
internal fun Chevron(tint: Color, direction: ChevronDirection) {
    Canvas(
        when (direction) {
            ChevronDirection.Down -> Modifier.size(width = 12.dp, height = 7.dp)
            ChevronDirection.Right -> Modifier.size(width = 7.dp, height = 12.dp)
        },
    ) {
        val stroke = 1.6.dp.toPx()
        val (start, mid, end) = when (direction) {
            ChevronDirection.Down -> Triple(
                Offset(0f, 0f),
                Offset(size.width / 2f, size.height),
                Offset(size.width, 0f),
            )
            ChevronDirection.Right -> Triple(
                Offset(0f, 0f),
                Offset(size.width, size.height / 2f),
                Offset(0f, size.height),
            )
        }
        drawLine(color = tint, start = start, end = mid, strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = mid, end = end, strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
internal fun CloseGlyph(tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        val stroke = 1.7.dp.toPx()
        drawLine(
            color = tint,
            start = Offset(size.width * 0.2f, size.height * 0.2f),
            end = Offset(size.width * 0.8f, size.height * 0.8f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.8f, size.height * 0.2f),
            end = Offset(size.width * 0.2f, size.height * 0.8f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
internal fun RefreshGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val stroke = 1.6.dp.toPx()
        val inset = stroke
        drawArc(
            color = tint,
            startAngle = -55f,
            sweepAngle = 285f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        // The arrowhead sits on the open end of the arc, pointing along it.
        val tip = Offset(size.width * 0.86f, size.height * 0.14f)
        drawLine(
            color = tint,
            start = Offset(tip.x - size.width * 0.20f, tip.y),
            end = tip,
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = tip,
            end = Offset(tip.x, tip.y + size.height * 0.20f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** An arrow pointing back into the app. */
@Composable
internal fun BackGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.8.dp.toPx()
        drawLine(
            color = tint,
            start = Offset(size.width * 0.62f, size.height * 0.20f),
            end = Offset(size.width * 0.32f, size.height * 0.50f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.32f, size.height * 0.50f),
            end = Offset(size.width * 0.62f, size.height * 0.80f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * A clock face: history, without a gear or a list.
 */
@Composable
internal fun HistoryGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.6.dp.toPx()
        val inset = stroke
        drawCircle(
            color = tint,
            radius = (size.width - inset * 2) / 2f,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(width = stroke),
        )
        // Ten past two: a clock that is obviously a picture of a clock.
        drawLine(
            color = tint,
            start = Offset(size.width * 0.5f, size.height * 0.5f),
            end = Offset(size.width * 0.5f, size.height * 0.26f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.5f, size.height * 0.5f),
            end = Offset(size.width * 0.70f, size.height * 0.60f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** Wi‑Fi arcs over a dot: the receiver, listening. */
@Composable
internal fun RadarGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.7.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height * 0.78f

        for (index in 0..2) {
            val radius = size.width * (0.16f + index * 0.24f)
            drawArc(
                color = tint,
                startAngle = -135f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(cx - radius, cy - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        drawCircle(color = tint, radius = stroke * 1.1f, center = Offset(cx, cy))
    }
}

/** The paper-plane arrow: a shaft and two barbs. */
@Composable
internal fun SendGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        drawLine(
            color = tint,
            start = Offset(size.width * 0.10f, size.height * 0.90f),
            end = Offset(size.width * 0.88f, size.height * 0.12f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.88f, size.height * 0.12f),
            end = Offset(size.width * 0.88f, size.height * 0.58f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.88f, size.height * 0.12f),
            end = Offset(size.width * 0.42f, size.height * 0.12f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** Three tracks with knobs: settings without a gear. */
@Composable
internal fun SlidersGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        val knobs = listOf(0.62f, 0.30f, 0.52f)

        for (index in 0..2) {
            val y = size.height * (0.18f + index * 0.32f)
            drawLine(
                color = tint,
                start = Offset(size.width * 0.06f, y),
                end = Offset(size.width * 0.94f, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = tint,
                radius = stroke * 1.6f,
                center = Offset(size.width * knobs[index], y),
            )
        }
    }
}

/**
 * Two machines and a path between them: the near phone in the accent because
 * this phone is the near one, the far screen grey because it has not arrived.
 */
@Composable
internal fun EmptyGlyph(near: Color, far: Color) {
    Canvas(Modifier.size(width = 120.dp, height = 64.dp)) {
        val stroke = 1.5.dp.toPx()

        // The near side: a phone.
        drawRoundRect(
            color = near,
            topLeft = Offset(size.width * 0.10f, size.height * 0.08f),
            size = Size(size.width * 0.18f, size.height * 0.74f),
            cornerRadius = CornerRadius(size.width * 0.035f),
            style = Stroke(stroke),
        )

        // The far side: a laptop, screen and base.
        drawRoundRect(
            color = far,
            topLeft = Offset(size.width * 0.70f, size.height * 0.10f),
            size = Size(size.width * 0.24f, size.height * 0.48f),
            cornerRadius = CornerRadius(size.width * 0.025f),
            style = Stroke(stroke),
        )
        drawLine(
            color = far,
            start = Offset(size.width * 0.67f, size.height * 0.70f),
            end = Offset(size.width * 0.97f, size.height * 0.70f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )

        // Three dots, not a line: nothing is connected yet.
        for (index in 0..2) {
            drawCircle(
                color = far.copy(alpha = 0.65f),
                radius = stroke * 0.85f,
                center = Offset(
                    size.width * (0.36f + index * 0.10f),
                    size.height * 0.42f,
                ),
            )
        }
    }
}

/** A clock face for the record behind the beacon: history, without a gear. */
@Composable
internal fun RecentGlyph(tint: Color) {
    Canvas(Modifier.size(24.dp)) {
        val stroke = 1.6.dp.toPx()
        val inset = stroke
        drawCircle(
            color = tint,
            radius = (size.width - inset * 2) / 2f,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(width = stroke),
        )
        // Ten past ten: both hands read at 24 dp, and the face is obviously a clock.
        drawLine(
            color = tint,
            start = Offset(size.width * 0.5f, size.height * 0.5f),
            end = Offset(size.width * 0.30f, size.height * 0.34f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.5f, size.height * 0.5f),
            end = Offset(size.width * 0.70f, size.height * 0.66f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
