package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/** 3.0.61: a picture put away while it waits comes back to the bit ([Packed]). */
class PackedTest {
    private fun grey(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v

    @Test fun a_picture_comes_back_as_it_was() {
        val r = Random(7)
        for (k in 0 until 240) {
            val w = 1 + r.nextInt(50); val h = 1 + r.nextInt(14)
            val px = IntArray(w * h) { i -> when (k % 4) { 0 -> (0xFF shl 24) or r.nextInt(1 shl 24); 1 -> grey(120 + r.nextInt(4)); 2 -> grey((i % w * 3 + i / w * 5) and 255); else -> if (i % 7 == 0) -1 else 0xFF shl 24 } }
            assertTrue("$k: $w×$h", px.contentEquals(Packed.of(px, w)!!.open()))
        }
    }

    @Test fun it_takes_little_room() {
        val r = Random(3); val w = 640; val h = 360
        val px = IntArray(w * h) { i -> grey((60 + i % w / 8 + i / w / 5 + r.nextInt(3)) and 255) }
        assertTrue(Packed.of(px, w)!!.size * 5 < px.size * 4)
    }

    /** (The engine's pictures are opaque; another is kept as it is.) */
    @Test fun one_with_a_pixel_that_is_not_opaque_is_not_put_away() = assertNull(Packed.of(intArrayOf(-1, 0x7FFFFFFF, -1), 3))
}
