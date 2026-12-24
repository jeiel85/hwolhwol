package com.jeiel85.hwolhwol.ui

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.hwolhwol.core.Flight
import com.jeiel85.hwolhwol.core.Move
import com.jeiel85.hwolhwol.core.Yard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        val sp = getSharedPreferences("play", Context.MODE_PRIVATE)
        setContent {
            var number by remember { mutableIntStateOf(sp.getInt("yard", 1)) }
            var album by rememberSaveable { mutableStateOf(false) }
            var on by remember { mutableStateOf(sp.getBoolean("sound", true)) }
            val flight = remember(number) { Flight(Yard(number), sp.getString("log", "").orEmpty()) }
            val hour = if (album) SEASONS[0] else flight.yard.season
            sound.on = on
            LaunchedEffect(hour) { (if (hour.ground.luminance() < .4f) SystemBarStyle.dark(0) else SystemBarStyle.light(0, 0)).let { enableEdgeToEdge(it, it) } }
            MaterialTheme(lightColorScheme(primary = hour.ink, surface = hour.ground, onSurface = hour.ink)) {
                Box(Modifier.fillMaxSize().background(hour.ground)) {
                    if (album) Album(if (flight.gone) number else number - 1, hour) { album = false }
                    else key(number) {
                        Play(flight, sound, on, { on = !on; sp.edit { putBoolean("sound", on) } }, { sp.edit { putString("log", it) } }, { album = true }) {
                            sp.edit { putInt("yard", number + 1); putString("log", "") }; number++
                        }
                    }
                }
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private val WORDS = listOf("빈 뜰에 바람이 지나가요.", "앞이 트이면 누구나 날 수 있어요.", "서두르지 않아도 차례는 와요.", "하늘은 넓어서 모두 자리가 있어요.", "오늘도 잘 보내 주었어요.")
private val FACING = listOf("위쪽", "오른쪽", "아래쪽", "왼쪽")

/** A bird on its way: flying off, or going up to what is in its way and back. [long] is how many seconds it takes, [t] how much of that has passed, from 0 to 1. */
private class Act(val move: Move, val feather: Color, val long: Float) { var t = 0f }
private class Mote(var at: Offset, val speed: Offset, var life: Float, val size: Float, val beat: Float)

@Composable
private fun Play(flight: Flight, sound: Sound, soundOn: Boolean, setSound: () -> Unit, save: (String) -> Unit, album: () -> Unit, next: () -> Unit) {
    val yard = flight.yard; val season = yard.season
    val haptic = LocalHapticFeedback.current
    var version by remember { mutableIntStateOf(0) }
    var time by remember { mutableFloatStateOf(0f) }
    var finished by remember { mutableStateOf(flight.gone) }
    // The rules know at once who has gone; the screen shows the birds on their way for a moment longer.
    val acts = remember { ArrayList<Act>() }
    // Birds that have just come back, each with how far its landing has got, from 0 to 1.
    val pops = remember { HashMap<Int, Float>() }
    val motes = remember { ArrayList<Mote>() }

    /** Touches the bird on [cell]: it flies or bumps, and the screen follows. */
    fun touch(cell: Int) {
        val move = flight.touch(cell) ?: return
        version++; save(flight.log)
        acts += Act(move, yard.feather(cell), if (move.flew) .3f + .07f * move.cells else .38f)
        if (move.flew) { sound.place(yard.birds - flight.left); haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } else sound.tok(.16f)
    }

    BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
        val px = LocalDensity.current.density
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
        val wide = w > h; val bar = 60 * px; val gap = 12 * px
        // On a screen wider than tall the yard takes the whole height and both bars stand in the column beside it: eight rows would otherwise be too small to touch.
        val area = if (wide) Rect(gap, gap, w * .58f, h - gap) else Rect(gap, bar, w - gap, h - bar - 4 * px)
        val plot = remember(w, h) { Plot(yard, area, 78 * px) }
        val c = plot.c

        LaunchedEffect(w, h) {
            var last = 0L
            while (true) withFrameNanos { t ->
                val dt = if (last == 0L) 0f else ((t - last) / 1e9f).coerceAtMost(.04f); last = t
                // The yard is drawn anew only while something in it moves.
                if (acts.isNotEmpty() || pops.isNotEmpty() || finished || motes.isNotEmpty()) time += dt
                acts.removeAll { a -> a.t += dt / a.long; a.t >= 1f }
                for (cell in pops.keys.toList()) { val v = pops.getValue(cell) + dt / .25f; if (v >= 1f) pops.remove(cell) else pops[cell] = v }
                // The yard is empty once the last bird is out of sight.
                if (flight.gone && acts.isEmpty() && !finished) { finished = true; sound.bowl(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                motes.removeAll { f -> f.at += f.speed * dt; f.life -= dt * .14f; f.life <= 0 }
                if (finished && motes.size < 26 && Random.nextFloat() < dt * 5) motes += Mote(Offset(Random.nextFloat() * w, h * (.1f + Random.nextFloat() * .7f)), Offset((Random.nextFloat() - .5f) * 24 * px, -(10 + Random.nextFloat() * 22) * px), 1f, (1.8f + Random.nextFloat() * 2.2f) * px, Random.nextFloat() * 6f)
            }
        }

        val saying = if (version >= 0 && finished) "${yard.number}번째 뜰에서 새 ${yard.birds}마리가 모두 날아갔어요" else "${yard.number}번째 뜰, 가로 ${yard.wide}칸 세로 ${yard.tall}칸, 새 ${flight.left}마리 남음"
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = saying }.pointerInput(w, h) {
            awaitEachGesture {
                val down = awaitFirstDown(); down.consume()
                val cell = plot.cellAt(down.position); var up: Offset? = null
                while (true) {
                    val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    // A touch that the system takes away comes as a lift already used up: it touches no bird.
                    if (!change.pressed) { if (!change.isConsumed) up = change.position; change.consume(); break }
                    change.consume()
                }
                // A bird is touched where the finger went down and came up on the same cell.
                if (cell != null && up != null && plot.cellAt(up) == cell) touch(cell)
            }
        }) {
            time; version
            lawn(plot, season)
            for (cell in 0 until yard.cells) if (flight.at(cell) == Yard.STUMP) stump(plot.middle(cell), c)
            for (cell in 0 until yard.cells) {
                val way = flight.at(cell); if (way !in Yard.UP..Yard.LEFT) continue
                var at = plot.middle(cell)
                // A bird that bumps goes up to what is in its way and comes back, and what it bumped into gives a little.
                val bump = acts.lastOrNull { !it.move.flew && it.move.cell == cell }
                if (bump != null) at += STEPS[way] * (sin(Math.PI.toFloat() * bump.t) * (bump.move.cells + .2f) * c)
                val pushed = acts.lastOrNull { !it.move.flew && it.move.into == cell && it.t > .38f && it.t < .62f }
                if (pushed != null) at += STEPS[pushed.move.way] * (sin(Math.PI.toFloat() * (pushed.t - .38f) / .24f) * .06f * c)
                bird(at, c, way, yard.feather(cell), flap = if (bump != null) sin(Math.PI.toFloat() * bump.t) else 0f, grow = pops[cell]?.let { .55f + .45f * it } ?: 1f)
            }
            // Those flying off are above the rest, faster and faster, and fade once they are past the edge.
            for (a in acts) if (a.move.flew) {
                val far = a.t * a.t * (a.move.cells + 1.8f)
                bird(plot.middle(a.move.cell) + STEPS[a.move.way] * (far * c), c, a.move.way, a.feather, flap = abs(sin(time * 20f)), alpha = (1.5f - (far - a.move.cells)).coerceIn(0f, 1f))
            }
            for (f in motes) { val a = (f.life * 3).coerceAtMost(1f); drawCircle(Color.White.copy(alpha = .85f * a), f.size * (.8f + .2f * sin(time * 3f + f.beat)), f.at + Offset(sin(time * 1.3f + f.beat) * 6 * px, 0f)) }
        }
        // The yard as a screen reader meets it: every bird with the way it faces, and every stump.
        if (version >= 0 && !flight.gone) for (cell in 0 until yard.cells) {
            val what = flight.at(cell); if (what == Yard.EMPTY) continue
            val words = "${cell / yard.wide + 1}행 ${cell % yard.wide + 1}열 " + if (what == Yard.STUMP) "그루터기" else "새, ${FACING[what]}을 봄"
            val m = plot.middle(cell)
            Box(Modifier.align(androidx.compose.ui.AbsoluteAlignment.TopLeft).absoluteOffset { IntOffset((m.x - c / 2).roundToInt(), (m.y - c / 2).roundToInt()) }.size((c / px).dp).semantics {
                contentDescription = words
                if (what != Yard.STUMP) onClick("날리기") { touch(cell); true }
            })
        }
        Row(Modifier.align(Alignment.TopEnd).fillMaxWidth(if (wide) .42f else 1f).height(60.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // In a narrow window the title gives way before the buttons do.
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Text("${yard.number}번째 뜰", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = season.ink, maxLines = 1, softWrap = false)
                Text(if (version >= 0) "${flight.left}마리 남음 · ${season.name.substringBefore(' ')}" else "", Modifier.weight(1f).padding(start = 10.dp), color = season.ink, fontSize = 14.sp, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            Tool(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", season.ink, setSound)
            Tool(Icons.Outlined.GridView, "지나온 뜰 보기", season.ink, album)
        }
        if (!finished) Row(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(if (wide) .42f else 1f).height(60.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(if (yard.number < 3) "새를 누르면 보는 쪽으로 날아가요. 앞이 막힌 새는 기다려요" else "",
                Modifier.weight(1f).padding(start = 4.dp), color = season.ink, fontSize = 14.sp, lineHeight = 19.sp, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Tool(Icons.AutoMirrored.Outlined.Undo, "하나 되돌리기", season.ink) {
                val cell = flight.undo() ?: return@Tool
                // The bird is back on its cell at once, also if it was still on its way out.
                acts.removeAll { it.move.cell == cell }; pops[cell] = 0f
                version++; save(flight.log); sound.tok(.18f)
            }
            Tool(Icons.Outlined.Lightbulb, "하나 날려 주기", season.ink) { flight.hint()?.let { touch(it) } }
        }
        // On a wide screen the panel stays under the top bar, so the sound and album buttons can still be pressed.
        AnimatedVisibility(finished, Modifier.align(if (wide) Alignment.CenterEnd else Alignment.BottomCenter).padding(top = if (wide) 60.dp else 0.dp).fillMaxWidth(if (wide) .42f else 1f), enter = slideInVertically { it / 2 } + fadeIn()) {
            Column(Modifier.verticalScroll(rememberScrollState()).background(season.ground.copy(alpha = .9f)).padding(24.dp)) {
                Text("${yard.birds}마리가 모두\n날아갔어요", color = season.ink, fontSize = 30.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold)
                Text((if (flight.bumps == 0) "한 번도 부딪히지 않았어요. " else "${flight.bumps}번 부딪혔지만 괜찮아요. ") + WORDS[yard.number % WORDS.size], Modifier.padding(top = 8.dp, bottom = 20.dp), color = season.ink, fontSize = 16.sp)
                Button(next, Modifier.widthIn(max = 360.dp).fillMaxWidth().height(56.dp), shape = RoundedCornerShape(28.dp), colors = ButtonDefaults.buttonColors(season.ink, season.ground)) { Text("다음 뜰로", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
            }
        }
    }
}

@Composable
private fun Tool(icon: ImageVector, name: String, ink: Color, onClick: () -> Unit) = IconButton(onClick) { Icon(icon, name, tint = ink) }

@Composable
private fun Album(done: Int, hour: Season, back: () -> Unit) {
    BackHandler(onBack = back)
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = WindowInsets.safeDrawing.add(WindowInsets(16.dp, 0.dp, 16.dp, 24.dp)).asPaddingValues(), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(bottom = 8.dp)) {
                IconButton(back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "뒤로", tint = hour.ink) }
                Text(if (done == 0) "아직 지나온 뜰이\n없어요" else "지나온 뜰\n${done}곳", fontSize = 28.sp, lineHeight = 37.sp, fontWeight = FontWeight.Bold, color = hour.ink)
            }
        }
        items(done) { k ->
            val i = done - k
            // Drawn once and off the main thread, so that scrolling only moves pictures.
            val card by produceState<Pair<Yard, ImageBitmap>?>(null, i) { value = withContext(Dispatchers.Default) { Yard(i).let { it to portrait(it) } } }
            val light = card?.first?.season ?: hour
            Column(Modifier.clip(RoundedCornerShape(20.dp)).background(if (card == null) hour.ink.copy(alpha = .08f) else lerpGround(light))) {
                Canvas(Modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "${i}번째 뜰" }) {
                    card?.let { drawImage(it.second, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) }
                }
                Text("${i}번째 · ${light.name}", Modifier.padding(start = 14.dp, bottom = 12.dp), color = if (card == null) hour.ink else light.ink, fontSize = 14.sp)
            }
        }
    }
}

/** A card is a little apart from the page it lies on, also when both have the same light. */
private fun lerpGround(hour: Season) = androidx.compose.ui.graphics.lerp(hour.ground, hour.ink, .07f)
