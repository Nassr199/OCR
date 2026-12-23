package com.abdulrahman.hardsubocr.core

/**
 * The Vision report written next to the SRT: one entry per image Vision read in this run, with
 * Vision's own text exactly as Google returned it, the text after ordering, the confidence, and
 * the focused second look when there was one. It shows that every image was read, and whether a
 * wrong line comes from Vision itself or from the app's processing. 3.0.52: and how many requests
 * it took, which is what Google counts. 3.0.53: images read by their letters alone give the text kept,
 * and under it all that was read of the line where the first look was not enough.
 */
object VisionReport {

    fun build(
        title: String, document: Boolean, language: String, traces: List<VisionEngine.Trace>, fromMemory: Int,
        model: String = "builtin/stable", requests: Int = 0
    ): String {
        val sb = StringBuilder()
        val pages = traces.any { it.byPage }
        sb.append("تقرير Google Vision — ").append(title).append('\n')
        sb.append("نوع الكشف: ").append(if (document) "نص كامل (DOCUMENT_TEXT_DETECTION)" else "نص متفرق (TEXT_DETECTION)")
            .append(" • لغة القراءة: ").append(language).append('\n')
        sb.append("النموذج: ").append(model).append('\n')
        sb.append("معالجة الصورة: ").append(if (pages) "عزل النص (تُرسل حروف عدة أسطر في الطلب الواحد)" else "الصورة الأصلية").append('\n')
        sb.append("صور قرأها Vision في هذه المرة: ").append(traces.size)
        if (requests > 0) sb.append(" • الطلبات المرسلة: ").append(requests)
        if (fromMemory > 0) sb.append(" • من ذاكرة الاستئناف (لم تُرسل): ").append(fromMemory)
        val second = traces.count { it.second != null || it.witnesses.isNotEmpty() }
        if (second > 0) {
            if (pages) sb.append(" • أسطر احتاجت أكثر من نظرة: ").append(second)
            else sb.append(" • قراءة ثانية للترجمة وحدها: ").append(second).append(" (اختيرت في ").append(traces.count { it.secondChosen }).append(')')
        }
        sb.append(
            if (pages) "\n«النص» = النص الناتج، قبل التنظيف والدمج. وتحته، حين تختلف القراءات، كل ما قُرئ من السطر ومصدره: حروفه معزولة بالشكل أو باللون، والصورة نفسها (Google Vision)، وقارئ التطبيق.\n\n"
            else "\n«Vision» = نصه كما أرسلته Google حرفيًا. «النص» = بعد ترتيب الكلمات، قبل التنظيف والدمج.\n\n"
        )
        val sorted = traces.sortedWith(compareBy<VisionEngine.Trace> { Timestamps.parseVsfName(it.name)?.first ?: Long.MAX_VALUE }.thenBy { it.name })
        for (t in sorted) {
            val ts = Timestamps.parseVsfName(t.name)
            if (ts != null) sb.append(Timestamps.srt(ts.first)).append(" → ").append(Timestamps.srt(ts.second)).append("  ")
            sb.append('[').append(t.name).append("]\n")
            fun sure() { if (t.confidence > 0) sb.append("  ثقة ").append((t.confidence * 100).toInt()).append('%') }
            if (t.byPage) {
                sb.append("  النص: «").append(one(t.text)).append('»'); sure(); sb.append('\n')
                for ((text, of) in t.witnesses.groupBy({ it.second }, { it.first })) sb.append("    «").append(one(text)).append("» ← ").append(of.joinToString("، ")).append('\n')
                continue
            }
            sb.append("  Vision: «").append(one(t.vision)).append("»\n")
            sb.append("  النص:   «").append(one(t.text)).append('»'); sure()
            sb.append('\n')
            t.second?.let {
                sb.append("  الترجمة وحدها: «").append(one(it)).append("» ← ").append(if (t.secondChosen) "اختيرت" else "بقيت الأولى").append('\n')
            }
            t.restored?.let {
                sb.append("  النص المعتمد من القراءتين: «").append(one(it)).append("»\n")
            }
        }
        return sb.toString()
    }

    private fun one(s: String) = if (s.isEmpty()) "—" else s.replace("\n", " ⏎ ")
}
