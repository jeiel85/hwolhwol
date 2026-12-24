package com.jeiel85.hwolhwol.core

/** What came of touching a bird: it [flew] off, or went [cells] cells and bumped into what is on [into] and came back. [cells] is how far it went before the edge or the bump. */
class Move(val cell: Int, val way: Int, val flew: Boolean, val cells: Int, val into: Int)

/** One yard being played: which birds have flown, in order, and how often a bird bumped. [log] is an earlier [Flight.log]. */
class Flight(val yard: Yard, log: String = "") {
    private val on = yard.start.copyOf()
    /** What was done, in order: a cell whose bird flew, or for a bump the cell as -(cell + 1). */
    private val done = ArrayList<Int>()

    init {
        // A log is used only when every flight and every bump in it could have happened.
        val sound = log.split(",").filter { it.isNotEmpty() }.all { text ->
            val bump = text.startsWith("x"); val cell = text.removePrefix("x").toIntOrNull()
            cell != null && touch(cell)?.flew == !bump
        }
        if (!sound) reset()
    }

    /** What is on [cell] now: a way a bird faces, [Yard.STUMP] or [Yard.EMPTY]. */
    fun at(cell: Int) = on[cell]
    private fun bird(cell: Int) = cell in on.indices && on[cell] in Yard.UP..Yard.LEFT
    /** Whether the bird on [cell] has a clear way out. False where no bird sits. */
    fun free(cell: Int) = bird(cell) && Yard.ahead(on, yard.wide, yard.tall, cell) < 0
    /** How many birds are still in the yard. */
    val left get() = on.count { it in Yard.UP..Yard.LEFT }
    val gone get() = left == 0
    /** How often a bird bumped into something. */
    val bumps get() = done.count { it < 0 }
    val log get() = done.joinToString(",") { if (it < 0) "x${-it - 1}" else "$it" }

    /** Touches the bird on [cell]: it flies off when its way is clear, and bumps and stays when not. Null where no bird sits. */
    fun touch(cell: Int): Move? {
        if (!bird(cell)) return null
        val way = on[cell]; val into = Yard.ahead(on, yard.wide, yard.tall, cell)
        if (into < 0) { on[cell] = Yard.EMPTY; done += cell; return Move(cell, way, true, Yard.run(yard.wide, yard.tall, cell, way), -1) }
        done += -(cell + 1)
        return Move(cell, way, false, kotlin.math.abs(into % yard.wide - cell % yard.wide) + kotlin.math.abs(into / yard.wide - cell / yard.wide) - 1, into)
    }

    /** Brings the bird that flew last back to its cell, and gives that cell; null when none has flown. Bumps stay counted. */
    fun undo(): Int? {
        val i = done.indexOfLast { it >= 0 }; if (i < 0) return null
        val cell = done.removeAt(i); on[cell] = yard.start[cell]
        return cell
    }

    fun reset() { yard.start.copyInto(on); done.clear() }

    /** A bird that can fly now: of those that can, the one behind which the most others wait in line; null when the yard is empty. */
    fun hint(): Int? = on.indices.filter { free(it) }.maxByOrNull { cell -> on.indices.count { bird(it) && Yard.ahead(on, yard.wide, yard.tall, it) == cell } * 100 - cell }
}
