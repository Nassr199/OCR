package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/**
 * 3.0.36: Subtitle Edit's encoding detection, reading and writing ([SeEncoding]), with the cases of its
 * own tests: Utf8DetectionTest, Utf16WithoutByteOrderMarkTest and the Arabic-script rows (and the rows
 * that must not become Arabic) of LanguageAutoDetectTest.AutoDetectAnsiEncodingKeepsText.
 */
class SeEncodingTest {
    private fun cs(codePage: Int): Charset = TextEnc.ofCodePage(codePage)!!.charset!!

    // ---------------------------------------------------------------- Utf8DetectionTest

    private val srt = "1\r\n00:00:01,000 --> 00:00:02,000\r\nOn va au café"

    @Test fun ansi_file_with_an_accent_at_the_end_is_not_utf8() {
        for (ending in listOf("\r\n", "\n", "")) {
            val text = srt + ending
            val bytes = text.toByteArray(cs(1252))
            val enc = SeEncoding.detect(bytes)
            assertTrue("«$ending»: ${enc.key}", !enc.isUtf8)
            assertEquals(text, SeEncoding.read(bytes, enc))
        }
    }

    @Test fun utf8_file_with_a_multibyte_letter_at_the_end_is_utf8() {
        for (last in listOf("On va au café", "日本語", "OK 😀")) {
            val bytes = ("1\r\n00:00:01,000 --> 00:00:02,000\r\n$last").toByteArray(Charsets.UTF_8)
            assertTrue(last, SeEncoding.detect(bytes).isUtf8)
        }
    }

    @Test fun large_utf8_file_cut_inside_a_letter_is_utf8() {
        for (padding in 0..2) {
            val sb = StringBuilder("x".repeat(padding))
            var i = 1
            while (sb.length < 400_000) { sb.append("$i\r\n00:00:01,000 --> 00:00:02,000\r\n日本語のテキストです。\r\n\r\n"); i++ }
            assertTrue("padding $padding", SeEncoding.detect(sb.toString().toByteArray(Charsets.UTF_8)).isUtf8)
        }
    }

    // ---------------------------------------------------------------- Utf16WithoutByteOrderMarkTest

    private val srt16 = "1\r\n00:00:00,000 --> 00:00:03,000\r\nNoris: So this is a timer? No, it’s the date?\r\n\r\n" +
        "2\r\n00:00:51,000 --> 00:00:56,000\r\nMax: Yes, I think it’s the amount of time.\r\n\r\n"

    @Test fun big_and_little_endian_are_detected() {
        assertEquals(1201, SeEncoding.utf16WithoutByteOrderMark(srt16.toByteArray(Charsets.UTF_16BE))?.codePage)
        assertEquals(1200, SeEncoding.utf16WithoutByteOrderMark(srt16.toByteArray(Charsets.UTF_16LE))?.codePage)
    }

    @Test fun eight_bit_and_utf8_text_is_not_utf16() {
        assertNull(SeEncoding.utf16WithoutByteOrderMark(srt16.toByteArray(Charsets.UTF_8)))
        assertNull(SeEncoding.utf16WithoutByteOrderMark(srt16.replace('’', '\'').toByteArray(Charsets.ISO_8859_1)))
        assertNull(SeEncoding.utf16WithoutByteOrderMark(ByteArray(10)))
    }

    @Test fun big_endian_srt_without_bom_opens() {
        val bytes = srt16.toByteArray(Charsets.UTF_16BE)
        val enc = SeEncoding.detect(bytes)
        assertEquals(1201, enc.codePage)
        val doc = SubFormats.load(SeEncoding.read(bytes, enc), "romania sub v3.srt")
        assertEquals(SubFormat.SUBRIP, doc.format)
        assertEquals(2, doc.entries.size)
        assertEquals("Max: Yes, I think it’s the amount of time.", doc.entries[1].text)
    }

    // ---------------------------------------------------------------- LanguageAutoDetectTest

    private fun buildSrt(cueCount: Int, vararg lines: String): String {
        val sb = StringBuilder()
        for (i in 0 until cueCount) {
            sb.append("${i + 1}\r\n00:00:${"%02d".format(i % 60)},000 --> 00:00:${"%02d".format(i % 60)},900\r\n${lines[i % lines.size]}\r\n\r\n")
        }
        return sb.toString()
    }

    private fun keepsText(codePage: Int, cueCount: Int, vararg lines: String) {
        val text = buildSrt(cueCount, *lines)
        val bytes = text.toByteArray(cs(codePage))
        val enc = SeEncoding.detectAnsi(bytes)
        assertEquals("${lines.first()}: ${enc.key}", text, String(bytes, enc.charset!!))
    }

    @Test fun arabic_script_in_1256_keeps_its_text() {
        // Arabic ، and ؟ are ¡ and ¿ in 1252, was taken as Spanish
        keepsText(1256, 40, "لا أعرف ماذا تفعل هنا؟", "هل يمكننا التحدث عن هذا غدا؟", "ماذا قال لك؟", "شكرا جزيلا، يا صديقي.")
        // Persian, was Hebrew in long files
        keepsText(1256, 120, "اينجا چه کار مي‌کني؟", "نمي‌دانم چه بگويم.", "بايد همين حالا برويم، وقت نداريم.", "خيلي ممنونم، دوست من.")
        // Urdu, was 1252
        keepsText(1256, 3, "تم يہاں کيا کر رہے ہو؟", "مجھے نہيں معلوم کيا کہوں.", "بہت شکريہ، دوست.")
        // Persian, one line: was ISO Greek
        keepsText(1256, 1, "ساکت باش!")
        keepsText(1256, 1, "دکتر گفت بايد استراحت کند.")
        // Persian, one cue: was ISO Arabic
        keepsText(1256, 1, "ديگر نمي‌توانم تحمل کنم.\r\nتو کي هستي؟")
        // Arabic, one line: was ISO Arabic
        keepsText(1256, 1, "أمي تنتظرنا.")
        // Central Kurdish: was GBK
        keepsText(1256, 5, "چاوترووکاندن", "هاوشانکراو", "زمان", "ئاگر", "زووم")
    }

    @Test fun western_text_falls_back_to_1252_and_keeps_it() {
        keepsText(1252, 8, "No sé què estàs fent aquí.", "Això no és gaire bo.", "És veritat.")
        keepsText(1252, 3, "Chi sei tu? Stavo solo passando di qui.", "Non lo sapevo.", "La stazione è a dieci minuti a piedi.")
        keepsText(1252, 12, "Nuk e di çfarë po bën këtu.", "A mund të flasim nesër për këtë?", "Kjo nuk është mirë.")
        keepsText(1252, 9, "Má ég fá meira kaffi?", "Þetta er ekki gott.", "Hvað sagði hann við þig?", "Getum við talað um þetta á morgun?", "Það er enginn á skrifstofunni.")
        keepsText(1252, 1, "- Sorry isn’t enough anymore.\r\n[sighs] I know, I know.")
        keepsText(1252, 3, "Waar is jou broer?\r\nOns moet nou gaan, daar is nie tyd nie.", "Ek weet nie wat om te sê nie.", "Ons moet nou gaan, daar is nie tyd nie.")
    }

    @Test fun all_caps_greek_and_czech_are_not_taken_for_arabic() {
        // all-caps Greek and Czech are Arabic letters in 1256: they must not be read as 1256
        for ((cp, lines) in listOf(
            1253 to arrayOf("ΠΟΥ ΗΣΟΥΝ ΟΛΗ ΤΗ ΝΥΧΤΑ;", "ΓΙΑΤΙ ΜΟΥ ΕΙΠΕΣ ΨΕΜΑΤΑ;"),
            1250 to arrayOf("ŽÁDNÝ PROBLÉM.", "ČEKÁM TADY UŽ DVĚ HODINY.")
        )) {
            val bytes = buildSrt(2, *lines).toByteArray(cs(cp))
            assertNotEquals(lines.first(), 1256, SeEncoding.detectAnsi(bytes).codePage)
        }
    }

    @Test fun hebrew_in_1255_is_hebrew() {
        val text = buildSrt(12, "אני לא יודע מה לעשות עכשיו.", "אתה בסדר? כן, תודה.", "מה הוא אמר לך היום?")
        val bytes = text.toByteArray(cs(1255))
        val enc = SeEncoding.detect(bytes)
        assertEquals(1255, enc.codePage)
        assertEquals(text, SeEncoding.read(bytes, enc))
    }

    // ---------------------------------------------------------------- the file as the editor opens and saves it

    private val arabicSrt = buildSrt(6, "مرحبًا، هذا ملف ترجمة قديم.", "هل تقرأ الحروف صحيحة الآن؟", "- نعم.\r\n- إذن لنحفظه.")

    @Test fun an_old_arabic_file_is_found_read_and_saved_as_utf8() {
        val old = arabicSrt.toByteArray(cs(1256))
        val enc = SeEncoding.detect(old)
        assertEquals(1256, enc.codePage)
        val doc = SubFormats.load(SeEncoding.read(old, enc), "قديم.srt")
        assertEquals(6, doc.entries.size)
        assertEquals("هل تقرأ الحروف صحيحة الآن؟", doc.entries[1].text)
        // saved: UTF-8 with its BOM, without, or in 1256 again (the same bytes as Subtitle Edit writes)
        val text = SubFormats.text(doc, "قديم", crlf = true)
        val withBom = SubFormats.bytes(doc, "قديم", TextEnc.Utf8WithBom, crlf = true)
        assertArrayEquals(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()), withBom.copyOf(3))
        assertEquals(text, String(withBom, 3, withBom.size - 3, Charsets.UTF_8))
        val noBom = SubFormats.bytes(doc, "قديم", TextEnc.Utf8WithoutBom, crlf = true)
        assertEquals(text, String(noBom, Charsets.UTF_8))
        assertEquals(TextEnc.Utf8WithBom, SeEncoding.detect(withBom))
        assertEquals(TextEnc.Utf8WithoutBom, SeEncoding.detect(noBom))
        assertArrayEquals(text.toByteArray(cs(1256)), SubFormats.bytes(doc, "قديم", enc, crlf = true))
    }

    @Test fun the_utf8_bom_is_dropped_on_reading_and_utf16_keeps_its_own() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + arabicSrt.toByteArray(Charsets.UTF_8)
        assertEquals(TextEnc.Utf8WithBom, SeEncoding.detect(bytes))
        assertEquals(arabicSrt, SeEncoding.read(bytes, TextEnc.Utf8WithBom))
        val le = TextEnc.ofCodePage(1200)!!
        val written = SeEncoding.write(arabicSrt, le)
        assertEquals(0xFF, written[0].toInt() and 0xFF)
        assertEquals(0xFE, written[1].toInt() and 0xFF)
        assertEquals(1200, SeEncoding.detect(written).codePage)
        assertEquals(arabicSrt, SeEncoding.read(written, le))
    }

    @Test fun letters_a_code_page_cannot_hold_are_counted_and_written_as_a_question_mark() {
        val enc = TextEnc.ofCodePage(1256)!!
        assertEquals(0, SeEncoding.unmappable("مرحبًا", enc))
        assertEquals(3, SeEncoding.unmappable("مرحبًا 日本語", enc))
        assertEquals(0, SeEncoding.unmappable("مرحبًا 日本語", TextEnc.Utf8WithBom))
        assertEquals("مرحبًا ???", String(SeEncoding.write("مرحبًا 日本語", enc), enc.charset!!))
    }

    @Test fun the_list_is_utf8_then_the_code_pages_from_874_up() {
        val all = TextEnc.all
        assertEquals(TextEnc.Utf8WithBom, all[0])
        assertEquals(TextEnc.Utf8WithoutBom, all[1])
        val pages = all.drop(2).map { it.codePage }
        assertTrue(pages.all { it >= 874 && it != 65001 })
        assertEquals(pages.sorted(), pages)
        assertTrue(1256 in pages && 1252 in pages && 28596 in pages)
        assertEquals("1256: العربية (Windows)", TextEnc.ofCodePage(1256)!!.title)
        assertEquals("1256: Arabic (Windows)", TextEnc.ofCodePage(1256)!!.key)
        assertEquals(TextEnc.ofCodePage(1256), TextEnc.ofKey("1256: Arabic (Windows)"))
    }

    @Test fun words_are_counted_as_whole_words_like_the_regex() {
        assertEquals(3, SeEncoding.Words.count("من هنا، ومن هناك من", arrayOf("من", "هناك")))
        assertEquals(0, SeEncoding.Words.count("منزل", arrayOf("من")))
        assertEquals(1, SeEncoding.Words.count("לא אף פעם לא", arrayOf("אף פעם")))
        assertEquals(1, SeEncoding.Words.count("نمی‌دانم", arrayOf("نمی‌دانم", "نمی")))
    }
}
