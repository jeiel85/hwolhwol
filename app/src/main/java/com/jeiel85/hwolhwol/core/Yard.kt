package com.jeiel85.hwolhwol.core

import kotlin.random.Random

/**
 * Yard [number]: a field of cells on which birds sit, each facing one of four ways, and from the sixth yard a few stumps stand.
 * A bird flies off the way it faces when nothing sits or stands between it and the edge. The same number always gives the same yard,
 * and every yard can be emptied: the birds were set down one by one, each with a clear way out past those already there,
 * so flying them off in the opposite order always works, and since a bird that has gone is in nobody's way, no order ever leads to a dead end.
 */
class Yard(val number: Int) {
    val wide = when { number <= 5 -> 4; number <= 14 -> 5; number <= 32 -> 6; else -> 7 }
    val tall = when { number <= 2 -> 4; number <= 9 -> 5; number <= 22 -> 6; number <= 32 -> 7; else -> 8 }
    val cells get() = wide * tall
    /** What is on every cell at the start, row by row: [EMPTY], [STUMP], or the way the bird there faces ([UP], [RIGHT], [DOWN], [LEFT]). */
    val start: IntArray
    /** How many birds sit in the yard at the start. */
    val birds: Int

    init {
        // Of forty yards laid out from this number the one is taken in which the birds wait behind one another the deepest, and of those as deep
        // the one in which the fewest can fly at once: there is then something to look for.
        var best = IntArray(0); var most = -1
        for (k in 0 until 40) {
            val made = lay(Random(number * 7919L + k)); val sat = made.count { it in UP..LEFT }
            val free = made.indices.count { made[it] in UP..LEFT && ahead(made, wide, tall, it) < 0 }
            // A yard in which some way is faced by no bird at all is read in one glance: it is taken only if no other was made.
            val ways = (UP..LEFT).count { way -> way in made }
            val worth = (if (ways == 4) 100_000 else 0) + rounds(made) * 1000 + (sat - free) * 100 / sat
            if (worth > most) { most = worth; best = made }
        }
        start = best; birds = best.count { it in UP..LEFT }
    }

    /** How many rounds it takes to empty the yard laid out as [made] when in each round every bird that can fly does so. */
    private fun rounds(made: IntArray): Int {
        val on = made.copyOf(); var rounds = 0
        while (true) {
            val free = on.indices.filter { on[it] in UP..LEFT && ahead(on, wide, tall, it) < 0 }
            if (free.isEmpty()) return rounds
            for (cell in free) on[cell] = EMPTY
            rounds++
        }
    }

    private fun lay(random: Random): IntArray {
        val on = IntArray(cells) { EMPTY }
        // Stumps never stand on the rim, where they would shut whole lines for good.
        if (number >= 6) repeat(1 + number % 3) { on[(1 + random.nextInt(tall - 2)) * wide + 1 + random.nextInt(wide - 2)] = STUMP }
        val wanted = cells * (62 + minOf(number, 26)) / 100
        var sat = 0
        // Several rounds over the cells in a new order each time: a cell with no clear way now has none later either, but one skipped by chance gets another turn.
        repeat(3) {
            for (cell in (0 until cells).shuffled(random)) {
                if (sat >= wanted || on[cell] != EMPTY) continue
                // The ways out that are clear, the long ones far more often than the short: a bird with a long way out is more likely to get one put
                // in front of it later. A bird on the rim looking straight out could never be in a line behind anyone, so that way is taken only when it is the only one.
                val ways = ArrayList<Int>(); var out = EMPTY
                for (way in UP..LEFT) {
                    on[cell] = way; val clear = ahead(on, wide, tall, cell) < 0; on[cell] = EMPTY
                    if (!clear) continue
                    val far = run(wide, tall, cell, way); if (far == 0) out = way else repeat(far * far) { ways += way }
                }
                if (ways.isEmpty() && out == EMPTY) continue
                on[cell] = if (ways.isEmpty()) out else ways[random.nextInt(ways.size)]; sat++
            }
        }
        return on
    }

    companion object {
        const val EMPTY = -1; const val UP = 0; const val RIGHT = 1; const val DOWN = 2; const val LEFT = 3; const val STUMP = 4
        private val DX = intArrayOf(0, 1, 0, -1); private val DY = intArrayOf(-1, 0, 1, 0)

        /** How many cells lie between [cell] and the edge the [way] it looks. */
        fun run(wide: Int, tall: Int, cell: Int, way: Int) = when (way) { UP -> cell / wide; RIGHT -> wide - 1 - cell % wide; DOWN -> tall - 1 - cell / wide; else -> cell % wide }

        /** The first cell with something on it in front of the bird on [cell], or -1 when its way to the edge is clear. */
        fun ahead(on: IntArray, wide: Int, tall: Int, cell: Int): Int {
            val way = on[cell]; var x = cell % wide + DX[way]; var y = cell / wide + DY[way]
            while (x in 0 until wide && y in 0 until tall) { if (on[y * wide + x] != EMPTY) return y * wide + x; x += DX[way]; y += DY[way] }
            return -1
        }
    }
}
