package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.26: the editor's operations. */
class SubEditTest {
    private val l = listOf(SubEntry(1000, 2000, "- هوليا\n- ابتعدي"), SubEntry(2000, 3000, "ماذا حدث؟"), SubEntry(5000, 6000, "ماذا حدث؟"))

    @Test
    fun merge_split_insert_delete() {
        assertEquals(SubEntry(1000, 3000, "- هوليا\n- ابتعدي\nماذا حدث؟"), SubEdit.mergeNext(l, 0)[0])
        // the same text twice (one subtitle the scene cut in two): once
        assertEquals(SubEntry(2000, 6000, "ماذا حدث؟"), SubEdit.mergeNext(l, 1)[1])
        val s = SubEdit.split(l, 0)
        // the time in proportion to the letters: 7 of 15
        assertEquals(listOf(SubEntry(1000, 1466, "- هوليا"), SubEntry(1466, 2000, "- ابتعدي")), s.take(2))
        val w = SubEdit.split(listOf(SubEntry(0, 900, "أنا طبيب هناك طعنة")), 0)
        assertEquals("أنا طبيب", w[0].text); assertEquals("هناك طعنة", w[1].text); assertEquals(w[0].endMs, w[1].startMs)
        assertEquals(SubEntry(3000, 4500, ""), SubEdit.insertAfter(l, 1)[2])
        assertEquals(SubEntry(3000, 4500, ""), SubEdit.insertAfter(l, 1)[2])
        assertEquals(2, SubEdit.delete(l, 0).size)
        assertEquals(SubEntry(2000, 2000, "ماذا حدث؟"), SubEdit.retime(l, 1, 2000, 1500)[1])
    }

    @Test
    fun flags_and_pictures() {
        val list = listOf(SubEntry(0, 1000, "Kurbanoğlu"), SubEntry(900, 1100, ""), SubEntry(2000, 3000, "سطر\nسطر\nسطر"))
        assertTrue(SubEdit.Flag.NOT_ARABIC in SubEdit.flags(list, 0))
        assertEquals(setOf(SubEdit.Flag.EMPTY, SubEdit.Flag.SHORT, SubEdit.Flag.OVERLAP), SubEdit.flags(list, 1))
        assertEquals(setOf(SubEdit.Flag.LONG), SubEdit.flags(list, 2))
        val pics = listOf(0L to 500L, 500L to 1600L, 1600L to 3000L)
        assertEquals(1, SubEdit.bestOverlap(400, 1500, pics))
        assertEquals(2, SubEdit.bestOverlap(2000, 3000, pics))
        assertEquals(-1, SubEdit.bestOverlap(4000, 5000, pics))
    }

    /** 3.0.62: a line without Arabic letters is one to look at in an Arabic subtitle; in an English one every line is so. */
    @Test fun a_subtitle_of_another_language_is_no_mistake() {
        fun of(vararg t: String) = t.mapIndexed { k, x -> SubEntry(k * 2_000L, k * 2_000L + 1_500, x) }
        val ar = of("هل رأيت إلى أين ذهب؟", "Kurbanoğlu", "أعرف ذلك", "12:30", "{\\i1}سأعود{\\i0} قبل أن تغيب الشمس"); assertTrue(SubEdit.arabic(ar))
        assertTrue(SubEdit.Flag.NOT_ARABIC in SubEdit.flags(ar, 1, SubEdit.arabic(ar)))
        val en = of("Did you see where he went?", "I know that", "…", "- Yes\n- No"); assertFalse(SubEdit.arabic(en)); assertTrue(en.indices.all { SubEdit.flags(en, it, SubEdit.arabic(en)).isEmpty() })
        // (what else is to be looked at still is)
        assertEquals(setOf(SubEdit.Flag.EMPTY), SubEdit.flags(en + SubEntry(20_000, 21_000, ""), 4, false))
        // a long one is looked at here and there, and a few lines in another language do not make it one
        val long = List(3_000) { k -> SubEntry(k * 1_000L, k * 1_000L + 900, if (k % 5 == 0) "One more sign" else "سطر رقم $k من الفيلم") }; assertTrue(SubEdit.arabic(long)); assertFalse(SubEdit.arabic(long.map { it.copy(text = "One more sign") }))
        assertTrue(SubEdit.arabic(emptyList())); assertTrue(SubEdit.arabic(of("…", "12")))
    }

    @Test
    fun se_timing_and_offset_rest() {
        val kept = SubEdit.setStartKeepDuration(l, 1, 2750)
        assertEquals(2750L, kept[1].startMs)
        assertEquals(3750L, kept[1].endMs)

        val dur = SubEdit.setDuration(l, 1, 1800)
        assertEquals(2000L, dur[1].startMs)
        assertEquals(3800L, dur[1].endMs)
        assertEquals(2100L, SubEdit.setDuration(l, 1, 20)[1].endMs)

        // WaveformSetStartAndOffsetTheRest: shifts index and all following cues preserving durations
        val shifted = SubEdit.setStartAndOffsetRest(l, 1, 2500)
        assertEquals(SubEntry(1000, 2000, "- هوليا\n- ابتعدي"), shifted[0])
        assertEquals(SubEntry(2500, 3500, "ماذا حدث؟"), shifted[1])
        assertEquals(SubEntry(5500, 6500, "ماذا حدث؟"), shifted[2])

        val before = SubEdit.insertBefore(l, 2)
        assertEquals(4, before.size)
        assertEquals(3476L, before[2].startMs)
        assertEquals(4976L, before[2].endMs)
    }

    @Test
    fun se_autobreak_unbreak_and_cps_metrics() {
        val longAr = "كانت القرية هادئة تمامًا قبل أن تصل الرسالة التي غيّرت مصير الجميع."
        val broken = SubEdit.autoBreak(longAr, maxLineLength = 42)
        val parts = broken.split('\n')
        assertEquals(2, parts.size)
        assertTrue(parts.all { it.length <= 42 })
        assertEquals(longAr, SubEdit.unbreak(broken))

        // Dialog dashes split between the two speakers
        val dialog = "- هل أنت متأكد مما تقول؟ - نعم، رأيته بنفسي."
        assertEquals("- هل أنت متأكد مما تقول؟\n- نعم، رأيته بنفسي.", SubEdit.autoBreak(dialog))

        // Preserves RLE/PDF embedding without stripping it
        val embedded = Rtl.embed(longAr)
        val embeddedBroken = SubEdit.autoBreak(embedded, maxLineLength = 42)
        assertTrue(embeddedBroken.contains(Rtl.RLE) && embeddedBroken.contains(Rtl.PDF))
        assertEquals(listOf(SubEdit.visibleCharCount("<i>مرحبا</i>\nبالجميع")), listOf(SubEdit.visibleCharCount("مرحبا بالجميع") - 1))
        assertEquals(listOf(5, 7), SubEdit.lineLengths("<i>مرحبا</i>\nبالجميع"))
        assertEquals(12.0, SubEdit.cps("<i>مرحبا</i>\nبالجميع", 0, 1000), 1e-6)
    }
}
