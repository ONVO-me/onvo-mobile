package me.onvo.design.components

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** How a mark is painted. */
internal enum class ArtPaint {
    /** A quiet shape in the back. */
    Soft,

    /** The main object: solid, with an ink outline, so it covers what is behind it. */
    Body,

    /** The one bright part. */
    Lemon,
    Line,

    /** An outline on lemon. */
    LineOnLemon,

    /** A quieter line for things like text. */
    Detail,

    /** A line in the page color that cuts a gap into what is below. */
    Gap,
}

/** One step of a picture, in a square of 120 by 120. */
internal class ArtMark(
    val paint: ArtPaint,
    val path: Path,
)

private fun path(
    paint: ArtPaint,
    build: Path.() -> Unit,
) = ArtMark(paint, Path().apply(build))

/** Center and radius. */
private fun circle(
    x: Float,
    y: Float,
    radius: Float,
    paint: ArtPaint,
) = path(paint) { addOval(Rect(Offset(x, y), radius)) }

/** Origin, size and corner radius. */
private fun box(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    radius: Float,
    paint: ArtPaint,
) = path(paint) { addRoundRect(RoundRect(Rect(Offset(x, y), Size(width, height)), CornerRadius(radius))) }

private fun line(
    x1: Float,
    y1: Float,
    x2: Float,
    y2: Float,
    paint: ArtPaint,
) = path(paint) {
    moveTo(x1, y1)
    lineTo(x2, y2)
}

/** Five points, the first one up. */
private fun star(
    x: Float,
    y: Float,
    radius: Float,
    paint: ArtPaint,
) = path(paint) {
    for (index in 0 until 10) {
        val angle = index * PI / 5 - PI / 2
        val reach = if (index % 2 == 0) radius else radius * 0.52f
        val px = x + (cos(angle) * reach).toFloat()
        val py = y + (sin(angle) * reach).toFloat()
        if (index == 0) moveTo(px, py) else lineTo(px, py)
    }
    close()
}

internal fun marksOf(art: EmptyArt): List<ArtMark> = when (art) {
    EmptyArt.Timeline -> timeline()
    EmptyArt.Inbox -> inbox()
    EmptyArt.Archive -> archive()
    EmptyArt.Sent -> sent()
    EmptyArt.Notifications -> notifications()
    EmptyArt.Profile -> profile()
    EmptyArt.Bookmarks -> bookmarks()
    EmptyArt.Search -> search()
    EmptyArt.Discover -> discover()
    EmptyArt.People -> people()
    EmptyArt.Games -> games()
    EmptyArt.Rooms -> rooms()
    EmptyArt.Reviews -> reviews()
    EmptyArt.Offline -> offline()
    EmptyArt.Locked -> locked()
    EmptyArt.Wait -> wait()
    EmptyArt.Broken -> broken()
}

private fun timeline() = listOf(
    box(38f, 22f, 58f, 40f, 12f, ArtPaint.Soft),
    box(22f, 38f, 72f, 52f, 14f, ArtPaint.Body),
    circle(40f, 56f, 8f, ArtPaint.Lemon),
    line(56f, 53f, 80f, 53f, ArtPaint.Line),
    line(56f, 62f, 70f, 62f, ArtPaint.Detail),
    line(34f, 77f, 72f, 77f, ArtPaint.Detail),
)

private fun inbox() = listOf(
    path(ArtPaint.Body) {
        moveTo(22f, 44f)
        cubicTo(22f, 33f, 29f, 26f, 40f, 26f)
        lineTo(70f, 26f)
        cubicTo(81f, 26f, 88f, 33f, 88f, 44f)
        lineTo(88f, 52f)
        cubicTo(88f, 63f, 81f, 70f, 70f, 70f)
        lineTo(44f, 70f)
        lineTo(30f, 80f)
        lineTo(30f, 68f)
        cubicTo(25f, 65f, 22f, 59f, 22f, 52f)
        close()
    },
    line(38f, 42f, 70f, 42f, ArtPaint.Line),
    line(38f, 53f, 54f, 53f, ArtPaint.Detail),
    box(60f, 60f, 40f, 30f, 14f, ArtPaint.Lemon),
    line(71f, 75f, 71.1f, 75f, ArtPaint.LineOnLemon),
    line(80f, 75f, 80.1f, 75f, ArtPaint.LineOnLemon),
    line(89f, 75f, 89.1f, 75f, ArtPaint.LineOnLemon),
)

private fun archive() = listOf(
    box(38f, 20f, 44f, 30f, 8f, ArtPaint.Soft),
    box(30f, 48f, 60f, 44f, 10f, ArtPaint.Body),
    box(24f, 34f, 72f, 20f, 8f, ArtPaint.Body),
    box(48f, 64f, 24f, 10f, 5f, ArtPaint.Lemon),
)

private fun sent() = listOf(
    line(22f, 82f, 36f, 82f, ArtPaint.Detail),
    line(30f, 93f, 48f, 93f, ArtPaint.Detail),
    path(ArtPaint.Body) {
        moveTo(96f, 26f)
        lineTo(24f, 52f)
        lineTo(50f, 64f)
        lineTo(64f, 92f)
        close()
    },
    path(ArtPaint.Lemon) {
        moveTo(96f, 26f)
        lineTo(50f, 64f)
        lineTo(64f, 92f)
        close()
    },
    path(ArtPaint.Line) {
        moveTo(96f, 26f)
        lineTo(24f, 52f)
        lineTo(50f, 64f)
        lineTo(64f, 92f)
        close()
    },
)

private fun notifications() = listOf(
    path(ArtPaint.Line) {
        moveTo(49f, 82f)
        cubicTo(50f, 97f, 70f, 97f, 71f, 82f)
    },
    path(ArtPaint.Body) {
        moveTo(30f, 80f)
        cubicTo(40f, 71f, 38f, 62f, 38f, 52f)
        cubicTo(38f, 37f, 47f, 28f, 60f, 28f)
        cubicTo(73f, 28f, 82f, 37f, 82f, 52f)
        cubicTo(82f, 62f, 80f, 71f, 90f, 80f)
        close()
    },
    circle(82f, 36f, 13f, ArtPaint.Lemon),
)

private fun profile() = listOf(
    box(26f, 24f, 68f, 72f, 18f, ArtPaint.Body),
    circle(60f, 50f, 11f, ArtPaint.Lemon),
    path(ArtPaint.Line) {
        moveTo(40f, 80f)
        cubicTo(43f, 65f, 77f, 65f, 80f, 80f)
    },
)

private fun bookmarks() = listOf(
    box(48f, 20f, 44f, 58f, 10f, ArtPaint.Soft),
    path(ArtPaint.Body) {
        moveTo(34f, 42f)
        cubicTo(34f, 34f, 39f, 29f, 47f, 29f)
        lineTo(67f, 29f)
        cubicTo(75f, 29f, 80f, 34f, 80f, 42f)
        lineTo(80f, 94f)
        lineTo(57f, 78f)
        lineTo(34f, 94f)
        close()
    },
    star(57f, 53f, 12f, ArtPaint.Lemon),
)

private fun search() = listOf(
    circle(78f, 36f, 14f, ArtPaint.Soft),
    line(73f, 73f, 94f, 94f, ArtPaint.Line),
    circle(54f, 54f, 28f, ArtPaint.Body),
    circle(54f, 54f, 13f, ArtPaint.Lemon),
)

private fun discover() = listOf(
    circle(60f, 60f, 37f, ArtPaint.Body),
    path(ArtPaint.Lemon) {
        moveTo(80f, 40f)
        lineTo(68f, 68f)
        lineTo(40f, 80f)
        lineTo(52f, 52f)
        close()
    },
    line(60f, 60f, 60.1f, 60f, ArtPaint.LineOnLemon),
)

private fun people() = listOf(
    circle(80f, 46f, 11f, ArtPaint.Lemon),
    path(ArtPaint.Lemon) {
        moveTo(62f, 90f)
        cubicTo(62f, 60f, 100f, 60f, 100f, 90f)
        close()
    },
    circle(46f, 42f, 14f, ArtPaint.Body),
    path(ArtPaint.Body) {
        moveTo(20f, 92f)
        cubicTo(20f, 56f, 72f, 56f, 72f, 92f)
        close()
    },
)

private fun games() = listOf(
    path(ArtPaint.Body) {
        moveTo(40f, 38f)
        lineTo(80f, 38f)
        cubicTo(96f, 38f, 104f, 58f, 104f, 76f)
        cubicTo(104f, 92f, 90f, 94f, 83f, 83f)
        lineTo(77f, 74f)
        lineTo(43f, 74f)
        lineTo(37f, 83f)
        cubicTo(30f, 94f, 16f, 92f, 16f, 76f)
        cubicTo(16f, 58f, 24f, 38f, 40f, 38f)
        close()
    },
    line(42f, 48f, 42f, 64f, ArtPaint.Line),
    line(34f, 56f, 50f, 56f, ArtPaint.Line),
    circle(73f, 50f, 5.5f, ArtPaint.Lemon),
    circle(87f, 60f, 5.5f, ArtPaint.Lemon),
)

private fun rooms() = listOf(
    // Four seats tucked under a round table, one of them taken.
    circle(34f, 34f, 14f, ArtPaint.Lemon),
    circle(86f, 34f, 14f, ArtPaint.Body),
    circle(34f, 86f, 14f, ArtPaint.Body),
    circle(86f, 86f, 14f, ArtPaint.Body),
    circle(60f, 60f, 29f, ArtPaint.Body),
    line(48f, 60f, 72f, 60f, ArtPaint.Line),
    line(60f, 48f, 60f, 72f, ArtPaint.Line),
)

private fun reviews() = listOf(
    path(ArtPaint.Body) {
        moveTo(20f, 44f)
        cubicTo(20f, 32f, 28f, 24f, 40f, 24f)
        lineTo(80f, 24f)
        cubicTo(92f, 24f, 100f, 32f, 100f, 44f)
        lineTo(100f, 60f)
        cubicTo(100f, 72f, 92f, 80f, 80f, 80f)
        lineTo(56f, 80f)
        lineTo(38f, 96f)
        lineTo(38f, 80f)
        cubicTo(27f, 79f, 20f, 71f, 20f, 60f)
        close()
    },
    star(60f, 53f, 17f, ArtPaint.Lemon),
)

private fun offline() = listOf(
    path(ArtPaint.Detail) {
        moveTo(22f, 52f)
        cubicTo(43f, 31f, 77f, 31f, 98f, 52f)
    },
    path(ArtPaint.Line) {
        moveTo(35f, 66f)
        cubicTo(49f, 52f, 71f, 52f, 85f, 66f)
    },
    circle(60f, 84f, 8f, ArtPaint.Lemon),
    line(32f, 28f, 88f, 84f, ArtPaint.Gap),
    line(32f, 28f, 88f, 84f, ArtPaint.Line),
)

private fun locked() = listOf(
    path(ArtPaint.Line) {
        moveTo(43f, 56f)
        lineTo(43f, 43f)
        cubicTo(43f, 20f, 77f, 20f, 77f, 43f)
        lineTo(77f, 56f)
    },
    box(30f, 52f, 60f, 44f, 13f, ArtPaint.Body),
    circle(60f, 70f, 7f, ArtPaint.Lemon),
    line(60f, 79f, 60f, 84f, ArtPaint.Line),
)

private fun wait() = listOf(
    circle(60f, 60f, 37f, ArtPaint.Body),
    path(ArtPaint.Lemon) {
        moveTo(60f, 60f)
        lineTo(60f, 34f)
        cubicTo(75f, 34f, 86f, 45f, 86f, 60f)
        close()
    },
)

private fun broken() = listOf(
    line(48f, 96f, 72f, 96f, ArtPaint.Line),
    box(20f, 34f, 72f, 50f, 13f, ArtPaint.Body),
    line(43f, 52f, 43f, 56f, ArtPaint.Line),
    line(65f, 52f, 65f, 56f, ArtPaint.Line),
    path(ArtPaint.Line) {
        moveTo(45f, 71f)
        cubicTo(49f, 65f, 59f, 65f, 63f, 71f)
    },
    path(ArtPaint.Lemon) {
        moveTo(92f, 14f)
        lineTo(74f, 40f)
        lineTo(87f, 40f)
        lineTo(82f, 60f)
        lineTo(102f, 31f)
        lineTo(89f, 31f)
        close()
    },
)
