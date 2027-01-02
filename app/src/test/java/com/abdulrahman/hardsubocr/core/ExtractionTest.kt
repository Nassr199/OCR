package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.60: a folder for each extraction, none written over by the next, and what is remembered of each. */
class ExtractionTest {
    @Test
    fun a_second_of_a_name_has_the_next_number() {
        assertEquals("الحلقة 10", Numbered.next("الحلقة 10", emptyList()))
        assertEquals("الحلقة 10", Numbered.next("الحلقة 10", listOf("الحلقة 1", "الحلقة 100", "الحلقة 10_RGBImages", "الحلقة 10 (نسخة)")))
        assertEquals("الحلقة 10 (2)", Numbered.next("الحلقة 10", listOf("الحلقة 10")))
        assertEquals("الحلقة 10 (4)", Numbered.next("الحلقة 10", listOf("الحلقة 10", "الحلقة 10 (3)")))
        // the first was deleted: its files may still be known by that number elsewhere, so the numbers go on
        assertEquals("الحلقة 10 (3)", Numbered.next("الحلقة 10", listOf("الحلقة 10 (2)")))
        // a card that does not tell large letters from small
        assertEquals("EP 10 (2)", Numbered.next("EP 10", listOf("ep 10")))
        // a name that ends in a number of its own
        assertEquals("فيلم (2007) (2)", Numbered.next("فيلم (2007)", listOf("فيلم (2007)", "فيلم")))
        assertEquals("فيلم (2008)", Numbered.next("فيلم", listOf("فيلم (2007)")))
    }

    @Test
    fun a_name_fits_any_card() {
        assertEquals("a_b_c", Numbered.fit("a/b:c")); assertEquals("نص", Numbered.fit(" نص. ")); assertEquals("_", Numbered.fit("  ")); assertEquals(120, Numbered.fit("x".repeat(300)).length)
    }

    @Test
    fun another_engines_subtitle_is_put_beside_the_first() {
        assertEquals("EP 10.srt", Extraction.srtName("EP 10", "Google Lens", listOf("EP 10_RGBImages")))
        assertEquals("EP 10 - Google Lens.srt", Extraction.srtName("EP 10", "Google Lens", listOf("EP 10.srt")))
        assertEquals("EP 10 - Google Lens (2).srt", Extraction.srtName("EP 10", "Google Lens", listOf("ep 10.srt", "EP 10 - Google Lens.srt")))
        assertEquals("EP 10 - a_b.srt", Extraction.srtName("EP 10", "a/b", listOf("EP 10.srt")))
    }

    private val low = listOf(floatArrayOf(0.02f, 0.7f, 0.98f, 0.98f)); private val high = floatArrayOf(0.02f, 0.02f, 0.98f, 0.28f)
    private val one = Extraction("f.mkv|700|90000", "f", Extraction.recipe(low, dark = false, dialogue = true, texts = true, lang = SubLang.ARABIC), "tree|doc", "tree|pic", null, 294, 0, listOf("Google Lens", "OCRmyPDF"), 1_767_000_000_000)

    @Test
    fun what_is_remembered_comes_back_as_it_was() {
        val two = one.copy(name = "ف «ثاني»", folder = "tree|2", pictures = null, texts = "tree|t", textCount = 3, readers = emptyList())
        assertEquals(listOf(one, two), Extraction.all(Extraction.text(listOf(one, two))))
        // a file cut short or another's: nothing, and no fault
        assertEquals(emptyList<Extraction>(), Extraction.all("[{\"film\":")); assertEquals(emptyList<Extraction>(), Extraction.all("{}"))
        assertEquals(listOf(one), Extraction.all("[{\"film\":\"x\"}," + Extraction.text(listOf(one)).drop(1)))
    }

    /** Pictures are offered in place of a scan only where a scan would give the very same ones. */
    @Test
    fun the_recipe_holds_whatever_changes_the_pictures() {
        val r = Extraction.recipe(low, dark = false, dialogue = true, texts = false, lang = SubLang.ARABIC)
        for (o in listOf(Extraction.recipe(low + high, false, true, false, SubLang.ARABIC), Extraction.recipe(low, true, true, false, SubLang.ARABIC), Extraction.recipe(low, false, true, true, SubLang.ARABIC), Extraction.recipe(low, false, false, true, SubLang.ARABIC), Extraction.recipe(low, false, true, false, SubLang.ENGLISH))) assertNotEquals(r, o)
        assertEquals("e${Extraction.ENGINE}|0.0200,0.7000,0.9800,0.9800|||ar", r)
        // a region put back where it was, by a finger or from the settings, is the same region
        assertEquals(r, Extraction.recipe(listOf(floatArrayOf(0.02f, 0.70000005f, 0.98f, 0.98f)), dark = false, dialogue = true, texts = false, lang = SubLang.ARABIC))
    }

    /** The one choice of where the letters are computed: what the two switches before it chose is kept. */
    @Test
    fun the_choice_of_processing_is_kept_from_the_versions_before() {
        assertEquals(Processing.AUTO, Processing.before(rust = true, gpu = true)); assertEquals(Processing.RUST, Processing.before(rust = true, gpu = false))
        assertEquals(Processing.GPU, Processing.before(rust = false, gpu = true)); assertEquals(Processing.KOTLIN, Processing.before(rust = false, gpu = false))
        for (p in Processing.entries) assertEquals(p, Processing.of(p.id)); assertNull(Processing.of("x")); assertNull(Processing.of(null))
    }
}
