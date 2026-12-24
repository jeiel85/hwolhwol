package com.jeiel85.hwolhwol

import com.jeiel85.hwolhwol.core.Flight
import com.jeiel85.hwolhwol.core.Yard
import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class CoreTest {
    private val yards = (1..60).map { Yard(it) }
    private fun Flight.lying() = IntArray(yard.cells) { at(it) }
    /** What stands in front of the bird on [cell], worked out here cell by cell without the game's help: the cell, or -1. */
    private fun blocker(yard: Yard, on: IntArray, cell: Int): Int {
        val line = when (on[cell]) {
            Yard.UP -> (cell - yard.wide downTo 0 step yard.wide).toList()
            Yard.DOWN -> (cell + yard.wide until yard.cells step yard.wide).toList()
            Yard.LEFT -> (cell - 1 downTo cell - cell % yard.wide).toList()
            else -> (cell + 1 until cell - cell % yard.wide + yard.wide).toList()
        }
        return line.firstOrNull { on[it] != Yard.EMPTY } ?: -1
    }

    @Test fun `every yard is the same each time, grows with its number, and leaves most birds waiting`() {
        println(yards.joinToString("; ") { yard -> "${yard.number}:${yard.wide}x${yard.tall} ${yard.birds} birds, ${yard.start.indices.count { yard.start[it] in Yard.UP..Yard.LEFT && blocker(yard, yard.start, it) < 0 }} free" })
        for (yard in yards) {
            assertArrayEquals(yard.start, Yard(yard.number).start); assertEquals(yard.cells, yard.start.size)
            assertTrue(yard.start.all { it in Yard.EMPTY..Yard.STUMP }); assertEquals(yard.birds, yard.start.count { it in Yard.UP..Yard.LEFT })
            val stumps = yard.start.indices.filter { yard.start[it] == Yard.STUMP }
            assertTrue(if (yard.number < 6) stumps.isEmpty() else stumps.size in 1..3)
            assertTrue("a stump on the rim", stumps.all { it % yard.wide in 1..yard.wide - 2 && it / yard.wide in 1..yard.tall - 2 })
            val free = yard.start.indices.count { yard.start[it] in Yard.UP..Yard.LEFT && blocker(yard, yard.start, it) < 0 }
            assertTrue("yard ${yard.number}: ${yard.birds} birds on ${yard.cells} cells", yard.birds >= yard.cells * 55 / 100)
            assertTrue("yard ${yard.number}: $free of ${yard.birds} can fly at once", free >= 1 && free * 2 <= yard.birds)
            // All four ways are faced somewhere, so the yard is not read in one glance.
            if (yard.number > 2) assertEquals(setOf(0, 1, 2, 3), yard.start.filter { it in Yard.UP..Yard.LEFT }.toSet())
        }
        assertEquals(listOf(4 to 4, 4 to 5, 5 to 5, 5 to 6, 6 to 6, 6 to 7, 7 to 8), yards.map { it.wide to it.tall }.distinct())
        assertTrue(yards.zipWithNext().all { (a, b) -> a.cells <= b.cells }); assertTrue(yards.first().birds <= 12 && yards.last().birds >= 40)
        assertTrue(yards.map { it.start.toList() }.toSet().size == yards.size)
    }

    @Test fun `a bird flies only when nothing is in front of it, and one that bumps stays where it sits`() {
        var flew = 0; var bumped = 0
        for (yard in yards.filter { it.number % 4 == 1 }) {
            val flight = Flight(yard); val random = Random(yard.number)
            repeat(yard.cells * 3) {
                val cell = random.nextInt(yard.cells); val was = flight.lying(); val bumps = flight.bumps; val left = flight.left
                val move = flight.touch(cell)
                if (was[cell] !in Yard.UP..Yard.LEFT) { assertNull(move); assertArrayEquals(was, flight.lying()); assertFalse(flight.free(cell)); return@repeat }
                val into = blocker(yard, was, cell); assertEquals(into < 0, move!!.flew); assertEquals(was[cell], move.way); assertEquals(cell, move.cell); assertEquals(into, move.into)
                if (into < 0) {
                    flew++; assertEquals(Yard.EMPTY, flight.at(cell)); assertEquals(left - 1, flight.left); assertEquals(bumps, flight.bumps)
                    // It went as many cells as lay between it and the edge.
                    assertEquals(when (move.way) { Yard.UP -> cell / yard.wide; Yard.DOWN -> yard.tall - 1 - cell / yard.wide; Yard.LEFT -> cell % yard.wide; else -> yard.wide - 1 - cell % yard.wide }, move.cells)
                    was[cell] = Yard.EMPTY; assertArrayEquals(was, flight.lying())
                } else {
                    bumped++; assertArrayEquals(was, flight.lying()); assertEquals(bumps + 1, flight.bumps); assertEquals(left, flight.left)
                    // It went up to the cell before what stands in its way.
                    val between = if (into / yard.wide == cell / yard.wide) kotlin.math.abs(into - cell) - 1 else kotlin.math.abs(into - cell) / yard.wide - 1
                    assertEquals(between, move.cells); assertTrue(was[into] != Yard.EMPTY)
                }
            }
            assertNull(flight.touch(-1)); assertNull(flight.touch(yard.cells))
        }
        assertTrue("$flew flew and $bumped bumped", flew > 150 && bumped > 300)
    }

    @Test fun `flying off whichever bird can, in any order, always empties the yard`() = yards.forEach { yard ->
        for (seed in 0 until 4) {
            val flight = Flight(yard); val random = Random(seed * 31L + yard.number); var rounds = 0
            while (!flight.gone) {
                val free = (0 until yard.cells).filter { flight.free(it) }
                assertTrue("yard ${yard.number}: ${flight.left} birds left and none can fly", free.isNotEmpty())
                assertEquals(free.toSet(), (0 until yard.cells).filter { flight.at(it) in Yard.UP..Yard.LEFT && blocker(yard, flight.lying(), it) < 0 }.toSet())
                assertTrue(flight.touch(free[random.nextInt(free.size)])!!.flew); rounds++
            }
            assertEquals(yard.birds, rounds); assertEquals(0, flight.bumps); assertEquals(0, flight.left)
            // Only the stumps are left, and nothing more can be touched.
            assertTrue((0 until yard.cells).all { flight.at(it) == Yard.EMPTY || flight.at(it) == Yard.STUMP }); assertTrue((0 until yard.cells).all { flight.touch(it) == null })
        }
    }

    @Test fun `help names a bird that can fly until none is left`() = yards.forEach { yard ->
        val flight = Flight(yard); var turns = 0
        while (true) { val cell = flight.hint() ?: break; assertTrue(flight.free(cell)); assertTrue(flight.touch(cell)!!.flew); turns++ }
        assertTrue(flight.gone); assertEquals(yard.birds, turns); assertEquals(0, flight.bumps); assertNull(flight.hint())
    }

    @Test fun `taking back returns the birds one by one in the opposite order, and bumps stay counted`() {
        val yard = yards[17]; val flight = Flight(yard); val seen = ArrayList<List<Int>>(); val cells = ArrayList<Int>()
        assertNull(flight.undo())
        val stuck = (0 until yard.cells).first { flight.at(it) in Yard.UP..Yard.LEFT && !flight.free(it) }
        repeat(8) { seen += flight.lying().toList(); val cell = flight.hint()!!; cells += cell; flight.touch(cell); if (it == 3) assertFalse(flight.touch(stuck)!!.flew) }
        assertEquals(1, flight.bumps)
        for (i in 7 downTo 0) { assertEquals(cells[i], flight.undo()); assertEquals(seen[i], flight.lying().toList()); assertEquals(1, flight.bumps) }
        assertNull(flight.undo()); assertEquals("x$stuck", flight.log); assertEquals(yard.birds, flight.left)
        // A bird that has come back can fly again.
        assertTrue(flight.touch(cells[0])!!.flew); assertEquals("x$stuck,${cells[0]}", flight.log)
    }

    @Test fun `a yard comes back from its log, and a log that could not have been played is not used`() {
        val yard = yards[25]; val flight = Flight(yard)
        val stuck = (0 until yard.cells).first { flight.at(it) in Yard.UP..Yard.LEFT && !flight.free(it) }; val first = flight.hint()!!
        flight.touch(stuck); repeat(6) { flight.touch(flight.hint()!!) }; flight.touch((0 until yard.cells).first { flight.at(it) in Yard.UP..Yard.LEFT && !flight.free(it) })
        val back = Flight(yard, flight.log)
        assertEquals(flight.log, back.log); assertArrayEquals(flight.lying(), back.lying()); assertEquals(2, back.bumps); assertEquals(yard.birds - 6, back.left)
        assertTrue(flight.log.startsWith("x$stuck,$first,"))
        val empty = yard.start.indexOfFirst { it == Yard.EMPTY }; val stump = yard.start.indexOfFirst { it == Yard.STUMP }
        // A bird that was in the way is said to have flown, one that was free is said to have bumped, the same bird flies twice, and cells where no bird sits.
        for (bad in listOf("$stuck", "x$first", "$first,$first", "$empty", "x$empty", "$stump", "x", "y3", "-1", "${yard.cells}", "$first,,x", "${flight.log},q")) {
            val made = Flight(yard, bad); assertEquals("log $bad", "", made.log); assertArrayEquals(yard.start, made.lying())
        }
        val whole = Flight(yard); while (!whole.gone) whole.touch(whole.hint()!!)
        assertTrue(Flight(yard, whole.log).gone)
    }

    @Test fun `birds wait behind one another several deep`() {
        // How many rounds it takes when in every round all birds that can fly do so together: one round would mean nobody was in anybody's way.
        val deep = yards.map { yard ->
            val flight = Flight(yard); var rounds = 0
            while (!flight.gone) { val free = (0 until yard.cells).filter { flight.free(it) }; free.forEach { flight.touch(it) }; rounds++ }
            rounds
        }
        println("rounds " + deep.withIndex().joinToString(" ") { "${it.index + 1}:${it.value}" })
        for ((i, rounds) in deep.withIndex()) if (i >= 2) assertTrue("yard ${i + 1} is empty after $rounds rounds", rounds >= 4)
        assertTrue("only ${deep.count { it >= 7 }} yards are seven rounds deep", deep.count { it >= 7 } >= 20)
    }
}
