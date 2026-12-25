package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class CueIndexTest {
    private fun e(a: Long, b: Long) = SubEntry(a, b, "x")

    @Test fun theSameAsGoingThroughThemAll() {
        val r = Random(7)
        repeat(60) { turn ->
            // lines that overlap, that stand in no order, that take no time
            val n = r.nextInt(0, 60)
            val l = List(n) { k -> val s = if (turn % 2 == 0) k * 700L + r.nextInt(900) else r.nextInt(40_000).toLong(); e(s, s + r.nextInt(0, 4_000)) }
            val x = CueIndex(l)
            repeat(300) {
                val ms = r.nextInt(-500, 46_000).toLong()
                val slow = l.indices.filter { ms >= l[it].startMs && ms < l[it].endMs }
                assertEquals(slow, x.at(ms))
                assertEquals(slow.firstOrNull(), x.one(ms))
                assertEquals(l.indices.filter { l[it].startMs > ms }.minWithOrNull(compareBy({ l[it].startMs }, { it })), x.after(ms))
                assertEquals(l.indices.filter { l[it].startMs < ms }.maxWithOrNull(compareBy({ l[it].startMs }, { it })), x.before(ms))
                val to = ms + r.nextInt(0, 5_000)
                assertEquals(l.indices.filter { l[it].endMs > ms && l[it].startMs <= to && l[it].endMs > l[it].startMs || l[it].endMs > ms && l[it].startMs <= to }.toSet(), x.within(ms, to).toSet())
            }
        }
    }

    @Test fun theEdges() {
        val x = CueIndex(listOf(e(1_000, 2_000), e(2_000, 3_000)))
        assertNull(x.one(999)); assertEquals(0, x.one(1_000)); assertEquals(0, x.one(1_999)); assertEquals(1, x.one(2_000)); assertNull(x.one(3_000))
        assertEquals(emptyList<Int>(), CueIndex(emptyList()).at(5)); assertNull(CueIndex(emptyList()).after(5)); assertNull(CueIndex(emptyList()).before(5))
    }
}
