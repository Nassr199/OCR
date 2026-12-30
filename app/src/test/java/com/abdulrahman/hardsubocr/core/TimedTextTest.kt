package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Test

/** 3.0.62: the lines of an MP4's own subtitle. */
class TimedTextTest {
    private fun u16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
    private fun line(t: ByteArray, vararg looks: IntArray): ByteArray = u16(t.size) + t + (if (looks.isEmpty()) ByteArray(0) else
        u16(0) + u16(10 + 12 * looks.size) + "styl".toByteArray() + u16(looks.size) + looks.fold(ByteArray(0)) { a, l -> a + u16(l[0]) + u16(l[1]) + u16(1) + byteArrayOf(l[2].toByte(), 18, (l[3] shr 16).toByte(), (l[3] shr 8).toByte(), l[3].toByte(), -1) })

    @Test fun `words and their looks`() {
        assertEquals("هل رأيت؟", TimedText.read(line("هل رأيت؟".toByteArray())))
        assertEquals("هل <i>رأيت</i>؟", TimedText.read(line("هل رأيت؟".toByteArray(), intArrayOf(3, 7, 2, 0xFFFFFF))))
        assertEquals("<font color=\"#ffee00\"><b>Yes</b></font><b>, I</b> do", TimedText.read(line("Yes, I do".toByteArray(), intArrayOf(0, 6, 1, 0xFFFFFF), intArrayOf(0, 3, 0, 0xFFEE00))))
        // white, as all of them are: nothing to say of it
        assertEquals("Yes", TimedText.read(line("Yes".toByteArray(), intArrayOf(0, 3, 0, 0xFFFFFF))))
        assertEquals("نعم", TimedText.read(line(byteArrayOf(-2, -1) + "نعم".toByteArray(Charsets.UTF_16BE)))); assertEquals("نعم", TimedText.read(line(byteArrayOf(-1, -2) + "نعم".toByteArray(Charsets.UTF_16LE))))
        assertEquals("", TimedText.read(ByteArray(2))); assertEquals("", TimedText.read(byteArrayOf(0, 9, 65)))
    }
}
