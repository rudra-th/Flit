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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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

/** Two arrows crossing: another name, another order. */
@Composable
internal fun ShuffleGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        val w = size.width
        val h = size.height

        val upper = Path().apply {
            moveTo(w * 0.08f, h * 0.72f)
            lineTo(w * 0.30f, h * 0.72f)
            cubicTo(w * 0.48f, h * 0.72f, w * 0.55f, h * 0.28f, w * 0.72f, h * 0.28f)
            lineTo(w * 0.80f, h * 0.28f)
        }
        val lower = Path().apply {
            moveTo(w * 0.08f, h * 0.28f)
            lineTo(w * 0.30f, h * 0.28f)
            cubicTo(w * 0.48f, h * 0.28f, w * 0.55f, h * 0.72f, w * 0.72f, h * 0.72f)
            lineTo(w * 0.80f, h * 0.72f)
        }
        drawPath(upper, tint, style = Stroke(width = stroke, cap = StrokeCap.Round))
        drawPath(lower, tint, style = Stroke(width = stroke, cap = StrokeCap.Round))

        fun head(y: Float) {
            drawLine(
                color = tint,
                start = Offset(w * 0.66f, y - h * 0.11f),
                end = Offset(w * 0.81f, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = tint,
                start = Offset(w * 0.66f, y + h * 0.11f),
                end = Offset(w * 0.81f, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
        head(h * 0.28f)
        head(h * 0.72f)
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

// ------------------------------------------------------------- intents --

/**
 * The six things a person can send, drawn at the size of a thumb's glance.
 * They share the 1.6 dp rounded stroke of every other mark in the app; a tile
 * glyph is a drawing, not an icon artifact.
 */

/** A document with a folded corner. */
@Composable
internal fun FileGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height
        val sheet = Path().apply {
            moveTo(w * 0.28f, h * 0.10f)
            lineTo(w * 0.60f, h * 0.10f)
            lineTo(w * 0.76f, h * 0.26f)
            lineTo(w * 0.76f, h * 0.90f)
            lineTo(w * 0.28f, h * 0.90f)
            close()
        }
        drawPath(
            path = sheet,
            color = tint,
            style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // The fold, then two lines of text under it.
        drawLine(
            color = tint,
            start = Offset(w * 0.60f, h * 0.10f),
            end = Offset(w * 0.60f, h * 0.26f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.60f, h * 0.26f),
            end = Offset(w * 0.76f, h * 0.26f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.40f, h * 0.56f),
            end = Offset(w * 0.64f, h * 0.56f),
            strokeWidth = stroke * 0.9f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.40f, h * 0.70f),
            end = Offset(w * 0.58f, h * 0.70f),
            strokeWidth = stroke * 0.9f,
            cap = StrokeCap.Round,
        )
    }
}

/** A frame, a sun and a ridge: the picture picker. */
@Composable
internal fun PhotoGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.14f, h * 0.18f),
            size = Size(w * 0.72f, h * 0.64f),
            cornerRadius = CornerRadius(w * 0.08f),
            style = Stroke(stroke),
        )
        drawCircle(
            color = tint,
            radius = w * 0.05f,
            center = Offset(w * 0.34f, h * 0.38f),
        )
        val ridge = Path().apply {
            moveTo(w * 0.20f, h * 0.72f)
            lineTo(w * 0.40f, h * 0.48f)
            lineTo(w * 0.54f, h * 0.62f)
            lineTo(w * 0.66f, h * 0.50f)
            lineTo(w * 0.82f, h * 0.72f)
        }
        drawPath(
            path = ridge,
            color = tint,
            style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/** Three written lines: a note, a link, an address. */
@Composable
internal fun TextGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height
        drawLine(
            color = tint,
            start = Offset(w * 0.20f, h * 0.28f),
            end = Offset(w * 0.80f, h * 0.28f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.20f, h * 0.50f),
            end = Offset(w * 0.68f, h * 0.50f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.20f, h * 0.72f),
            end = Offset(w * 0.56f, h * 0.72f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** A clipboard: the thing the system has right now. */
@Composable
internal fun PasteGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.24f, h * 0.18f),
            size = Size(w * 0.52f, h * 0.72f),
            cornerRadius = CornerRadius(w * 0.06f),
            style = Stroke(stroke),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.38f, h * 0.08f),
            size = Size(w * 0.24f, h * 0.16f),
            cornerRadius = CornerRadius(w * 0.05f),
            style = Stroke(stroke),
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.36f, h * 0.46f),
            end = Offset(w * 0.64f, h * 0.46f),
            strokeWidth = stroke * 0.9f,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(w * 0.36f, h * 0.62f),
            end = Offset(w * 0.58f, h * 0.62f),
            strokeWidth = stroke * 0.9f,
            cap = StrokeCap.Round,
        )
    }
}

/** A folder with a tab, kept whole. */
@Composable
internal fun FolderGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height
        val folder = Path().apply {
            moveTo(w * 0.12f, h * 0.32f)
            lineTo(w * 0.38f, h * 0.32f)
            lineTo(w * 0.46f, h * 0.42f)
            lineTo(w * 0.88f, h * 0.42f)
            lineTo(w * 0.88f, h * 0.84f)
            lineTo(w * 0.12f, h * 0.84f)
            close()
        }
        drawPath(
            path = folder,
            color = tint,
            style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

/**
 * The app grid, struck through. The lock badge lives outside this drawing so
 * the strike can be the glyph's own line; an app list is not something this
 * build reads, and the mark says so before the footnote does.
 */
@Composable
internal fun AppGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height
        val cell = w * 0.17f
        for (row in 0..2) {
            for (col in 0..2) {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(
                        w * (0.13f + col * 0.27f),
                        h * (0.13f + row * 0.27f),
                    ),
                    size = Size(cell, cell),
                    cornerRadius = CornerRadius(cell * 0.28f),
                    style = Stroke(stroke * 0.75f),
                )
            }
        }
        drawLine(
            color = tint,
            start = Offset(w * 0.20f, h * 0.82f),
            end = Offset(w * 0.82f, h * 0.20f),
            strokeWidth = stroke * 1.15f,
            cap = StrokeCap.Round,
        )
    }
}

/** The small badge on the App tile: built later. */
@Composable
internal fun LockGlyph(tint: Color) {
    Canvas(Modifier.size(12.dp)) {
        val stroke = 1.4.dp.toPx()
        val w = size.width
        val h = size.height
        drawArc(
            color = tint,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.30f, h * 0.10f),
            size = Size(w * 0.40f, h * 0.40f),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.20f, h * 0.42f),
            size = Size(w * 0.60f, h * 0.46f),
            cornerRadius = CornerRadius(w * 0.10f),
            style = Stroke(stroke),
        )
    }
}

/** The completion line, drawn along its path once. */
@Composable
internal fun CheckGlyph(tint: Color, size: Int = 18) {
    Canvas(Modifier.size(size.dp)) {
        val stroke = (size * 0.11f).dp.toPx()
        val w = this.size.width
        val h = this.size.height
        val check = Path().apply {
            moveTo(w * 0.18f, h * 0.52f)
            lineTo(w * 0.42f, h * 0.74f)
            lineTo(w * 0.84f, h * 0.26f)
        }
        drawPath(
            path = check,
            color = tint,
            style = Stroke(stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
