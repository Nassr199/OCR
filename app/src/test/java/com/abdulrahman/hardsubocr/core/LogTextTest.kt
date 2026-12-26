package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogTextTest {
    private fun row(s: String) = LogText.of(s)

    @Test fun aLineReadSaysItsTimeAndText() {
        val r = row("✓ 0_12_04_310__0_12_06_120  ←  هوليا هي آخر همي الآن")
        assertEquals(LogText.Kind.READ, r.kind)
        assertEquals(724_310L, r.at)
        assertNull(r.name)
        assertEquals("هوليا هي آخر همي الآن", r.text)
        // a name cut short, or with VideoSubFinder's own numbers after the times
        assertEquals(3_724_310L, row("✖ 1_02_04_310__1_02_06_120_00  —  انتهت مهلة الاتصال").at)
        assertEquals(LogText.Kind.FAILED, row("✖ 1_02_04_310__1_02_06_120_00  —  انتهت مهلة الاتصال").kind)
        assertEquals(LogText.Kind.KEPT, row("♻ 0_12_13_200__0_12_15_000  ←  أريد أمي").kind)
    }

    @Test fun aPictureWithNoSubtitleSaysItsTimeToo() {
        // (its name stood in the line, turned round by the Arabic beside it)
        val r = row("○ 2_08_02_708__2_08_03_740_000  —  لا توجد ترجمة")
        assertEquals(LogText.Kind.EMPTY, r.kind)
        assertEquals(7_682_708L, r.at)
        assertNull(r.name)
        assertEquals("لا توجد ترجمة", r.text)
        val a = row("↻ 0_12_04_310__0_12_06_120: لم يُعِد النموذج نصًا، تُقرأ الصورة مرة أخرى")
        assertEquals(LogText.Kind.AGAIN, a.kind); assertEquals(724_310L, a.at); assertEquals("لم يُعِد النموذج نصًا، تُقرأ الصورة مرة أخرى", a.text)
        // a word on the whole job is a note, whatever its mark
        assertEquals(LogText.Kind.NOTE, row("○ تم تجاهل 3 صورة بدون توقيت في الاسم").kind)
        assertEquals("تم تجاهل 3 صورة بدون توقيت في الاسم", row("○ تم تجاهل 3 صورة بدون توقيت في الاسم").text)
        // a line that begins with a dash keeps it
        assertEquals("- هوليا", row("✓ 0_12_04_310__0_12_06_120  ←  - هوليا").text)
    }

    @Test fun aPictureOfAnotherNameKeepsIt() {
        val r = row("✓ IMG_2031  ←  بخير أجل أنا بخير")
        assertNull(r.at)
        assertEquals("IMG_2031", r.name)
        assertEquals("بخير أجل أنا بخير", r.text)
    }

    @Test fun picturesRetriesAndNotes() {
        val p = row("🖼 00:12:11,000 → 00:12:12,900  (المنطقة 2)")
        assertEquals(LogText.Kind.PICTURE, p.kind)
        assertEquals(731_000L, p.at)
        assertEquals("صورة سطر • 1.9 ث • المنطقة 2", p.text)
        assertEquals("إعادة (1) بعد 4.0 ث — مزدحم", row("↻ إعادة (1) بعد 4.0 ث — مزدحم").text)
        assertEquals(LogText.Kind.AGAIN, row("↻ إعادة (1) بعد 4.0 ث — مزدحم").kind)
        assertEquals(LogText.Kind.NOTE, row("✓ Google Lens جاهز — المرحلة 1: استخراج صور الترجمة كلها").kind)
        assertEquals(LogText.Kind.NOTE, row("🖥 Vulkan على Adreno: مطابق").kind)
        assertEquals("Vulkan على Adreno: مطابق", row("🖥 Vulkan على Adreno: مطابق").text)
        // (this one counts among the letters, not the signs)
        assertEquals("شبكات عزل النص بطيئة", row("ℹ شبكات عزل النص بطيئة").text)
        assertEquals(LogText.Kind.WARN, row("⚠️ الشبكة بطيئة").kind)
        assertEquals("الشبكة بطيئة", row("⚠️ الشبكة بطيئة").text)
        assertEquals("", row("").text)
    }

    @Test fun thePhaseInItsParts() {
        val a = LogText.phase("المرحلة 2 من 2 · قراءة النصوص بـ Gemini (gemini-3.5-flash-lite)")
        assertEquals("المرحلة 2 من 2", a.stage); assertEquals("قراءة النصوص بـ Gemini", a.work); assertEquals("gemini-3.5-flash-lite", a.by)
        val b = LogText.phase("المرحلة 1 من 2 · استخراج الصور 64% • 41230 إطار • 612 ترجمة")
        assertEquals("المرحلة 1 من 2", b.stage); assertEquals("استخراج الصور", b.work); assertEquals("", b.by)
        assertEquals("كتابة ملف الترجمة", LogText.phase("كتابة ملف الترجمة").work)
        assertEquals("", LogText.phase("").work)
    }
}
