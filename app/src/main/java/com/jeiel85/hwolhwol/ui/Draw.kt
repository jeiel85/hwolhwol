package com.jeiel85.hwolhwol.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.jeiel85.hwolhwol.core.Yard
import kotlin.math.floor

/** The time of year a yard lies in. */
class Season(val name: String, ground: Long, grass: Long, ink: Long) { val ground = Color(ground); val grass = Color(grass); val ink = Color(ink) }
val SEASONS = listOf(Season("봄 뜰", 0xFFEEF5E6, 0xFFCDE5BC, 0xFF2D472B), Season("여름 뜰", 0xFFE2F2EC, 0xFFB9E0D0, 0xFF1D4741), Season("가을 뜰", 0xFFF7EDDB, 0xFFEAD2A6, 0xFF58391B), Season("겨울밤 뜰", 0xFF1B2536, 0xFF2E3D58, 0xFFE8EEF8))
val Yard.season get() = SEASONS[(number - 1) % SEASONS.size]
private val FEATHERS = listOf(0xFFF6C453, 0xFFF28B82, 0xFF7FB2F0, 0xFFB79AE0, 0xFFF4EFE6, 0xFF7CCBA2).map { Color(it) }
/** The colour of the bird that sits on [cell] at the start: only for the eye, it says nothing about the way it faces. */
fun Yard.feather(cell: Int) = FEATHERS[(cell * 7 + cell / wide * 3 + number).mod(FEATHERS.size)]
/** One cell's step each way a bird can face: up, right, down, left. */
val STEPS = listOf(Offset(0f, -1f), Offset(1f, 0f), Offset(0f, 1f), Offset(-1f, 0f))

/** Where the cells of a yard lie in [area]; the same for the screen and the touches. */
class Plot(val yard: Yard, area: Rect, most: Float) {
    /** A split screen can leave no room at all; the cells are then small, never of no size. */
    val c = minOf(area.width / (yard.wide + .5f), area.height / (yard.tall + .5f), most).coerceAtLeast(4f)
    val left = area.center.x - yard.wide * c / 2
    val top = area.center.y - yard.tall * c / 2
    val board = Rect(left, top, left + yard.wide * c, top + yard.tall * c)
    /** The cell under [p], counted row by row; null beside the yard. */
    fun cellAt(p: Offset): Int? {
        val x = floor((p.x - left) / c).toInt(); val y = floor((p.y - top) / c).toInt()
        return if (x in 0 until yard.wide && y in 0 until yard.tall) y * yard.wide + x else null
    }
    fun middle(cell: Int) = Offset(left + (cell % yard.wide + .5f) * c, top + (cell / yard.wide + .5f) * c)
}

/** The lawn with a paler patch for every cell. */
fun DrawScope.lawn(plot: Plot, season: Season) {
    val c = plot.c; val rim = c * .2f; val b = plot.board
    drawRoundRect(lerp(season.grass, season.ink, .22f), b.topLeft - Offset(rim, rim - c * .07f), Size(b.width + rim * 2, b.height + rim * 2), CornerRadius(c * .42f))
    drawRoundRect(season.grass, b.topLeft - Offset(rim, rim), Size(b.width + rim * 2, b.height + rim * 2), CornerRadius(c * .42f))
    val patch = lerp(season.grass, season.ground, .45f)
    for (cell in 0 until plot.yard.cells) { val m = plot.middle(cell); drawRoundRect(patch, m - Offset(c * .44f, c * .44f), Size(c * .88f, c * .88f), CornerRadius(c * .2f)) }
}

/** A tree stump seen from above. */
fun DrawScope.stump(at: Offset, c: Float) {
    drawCircle(Color.Black.copy(alpha = .14f), c * .36f, at + Offset(0f, c * .06f))
    drawCircle(Color(0xFF7A5536), c * .36f, at); drawCircle(Color(0xFFD9B98C), c * .28f, at)
    for (k in listOf(.2f, .12f)) drawCircle(Color(0xFFB08F63), c * k, at, style = Stroke(c * .025f))
    drawCircle(Color(0xFFB08F63), c * .03f, at)
}

/**
 * A bird seen from above at [at], its beak the [way] it faces. [flap] from 0 to 1 spreads its wings, [alpha] fades it, [grow] scales it.
 * The shadow stays under it whichever way it is turned.
 */
fun DrawScope.bird(at: Offset, c: Float, way: Int, feather: Color, flap: Float = 0f, alpha: Float = 1f, grow: Float = 1f) {
    if (alpha <= 0f || c <= 0f) return
    val s = c * grow; val dark = lerp(feather, Color(0xFF4A3A2A), .22f).copy(alpha = alpha); val pale = lerp(feather, Color.White, .35f).copy(alpha = alpha)
    drawOval(Color.Black.copy(alpha = .13f * alpha), at + Offset(-s * .27f, -s * .2f + s * (.07f + .1f * flap)), Size(s * .54f, s * .56f))
    rotate(way * 90f, at) {
        // Drawn facing up: the tail behind, the wings at the sides, then body, head, beak and eyes.
        drawPath(Path().apply { moveTo(at.x - s * .09f, at.y + s * .2f); lineTo(at.x + s * .09f, at.y + s * .2f); lineTo(at.x + s * .15f, at.y + s * .41f); lineTo(at.x - s * .15f, at.y + s * .41f); close() }, dark)
        val span = s * (.16f + .2f * flap)
        for (side in listOf(-1f, 1f)) drawOval(dark, Offset(at.x + side * s * .2f - (if (side < 0) span else 0f), at.y - s * .1f), Size(span, s * .36f))
        drawOval(feather.copy(alpha = alpha), at + Offset(-s * .22f, -s * .2f), Size(s * .44f, s * .52f))
        drawCircle(pale, s * .17f, at + Offset(0f, -s * .2f))
        drawPath(Path().apply { moveTo(at.x - s * .065f, at.y - s * .34f); lineTo(at.x + s * .065f, at.y - s * .34f); lineTo(at.x, at.y - s * .46f); close() }, Color(0xFFF08A3C).copy(alpha = alpha))
        for (side in listOf(-1f, 1f)) drawCircle(Color(0xFF33261A).copy(alpha = alpha), s * .028f, at + Offset(side * s * .085f, -s * .25f))
    }
}

/** A yard as it lay at the start, as a picture for the album. */
fun portrait(yard: Yard, side: Int = 420) = ImageBitmap(side, side).also {
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(it), Size(side.toFloat(), side.toFloat())) {
        val plot = Plot(yard, Rect(0f, 0f, side.toFloat(), side.toFloat()).deflate(side * .03f), side.toFloat())
        lawn(plot, yard.season)
        for (cell in 0 until yard.cells) when (val what = yard.start[cell]) { Yard.EMPTY -> Unit; Yard.STUMP -> stump(plot.middle(cell), plot.c); else -> bird(plot.middle(cell), plot.c, what, yard.feather(cell)) }
    }
}
