package com.abdulrahman.hardsubocr.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * 3.0.49: a Hugging Face repository as the model list sees it. The user pastes the repository (or any link inside
 * it); its file list (Hugging Face's API, with each large file's SHA-256) gives the model files to choose from and
 * the vision file (mmproj) that goes with them, so nothing is typed by hand, and a repository the app cannot use is
 * explained before anything downloads: no GGUF at all (Qualcomm AI Hub's pre-compiled NPU bundles such as
 * qualcomm/Qwen3-4B, PyTorch weights), or GGUF without a vision file (a text model: it cannot read a picture).
 */
object HfRepo {
    data class Entry(val path: String, val size: Long, val sha256: String) {
        val name: String get() = path.substringAfterLast('/')
        /** "Q4_K_M", "UD-Q4_K_XL", "BF16"… from the file's name, or "". */
        val quant: String get() = quantOf(name)
    }

    /** A repository's usable files: the models (smallest first) and the vision files (the best first). */
    data class Listing(val repo: String, val revision: String, val models: List<Entry>, val vision: List<Entry>, val splitModels: Int, val ggufCount: Int)

    /** "org/name" and the revision from what the user pasted: the name itself, or a page, file or download link. */
    fun parse(input: String): Pair<String, String>? {
        var s = input.trim().removeSuffix("/")
        if (s.isEmpty()) return null
        s = s.removePrefix("https://").removePrefix("http://").removePrefix("www.")
        s = s.removePrefix("huggingface.co/").removePrefix("hf.co/")
        s = s.substringBefore('?').substringBefore('#')
        val parts = s.split('/').filter { it.isNotEmpty() }
        if (parts.size < 2 || parts[0] in setOf("datasets", "spaces", "api")) return null
        val ok = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
        if (!ok.matches(parts[0]) || !ok.matches(parts[1])) return null
        val rev = if (parts.size >= 4 && parts[2] in setOf("tree", "blob", "resolve")) parts[3] else "main"
        return "${parts[0]}/${parts[1]}" to rev
    }

    /** The file a pasted link points at ("…/blob/main/x-Q4_0.gguf" → "x-Q4_0.gguf"), to choose it first. */
    fun pastedFile(input: String): String? {
        val s = input.trim().substringBefore('?')
        val m = Regex("/(?:blob|resolve)/[^/]+/(.+)$").find(s) ?: return null
        return m.groupValues[1].takeIf { it.endsWith(".gguf", ignoreCase = true) }
    }

    fun treeUrl(repo: String, revision: String) = "https://huggingface.co/api/models/$repo/tree/$revision?recursive=true"

    fun fileUrl(repo: String, revision: String, path: String) =
        "https://huggingface.co/$repo/resolve/$revision/" + path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** Hugging Face's file list (JSON) → its files. */
    fun entries(json: String): List<Entry> {
        val arr = Json.parseToJsonElement(json) as? JsonArray ?: return emptyList()
        return arr.mapNotNull { e ->
            val o = e as? JsonObject ?: return@mapNotNull null
            if (o["type"]?.jsonPrimitive?.content != "file") return@mapNotNull null
            val path = o["path"]?.jsonPrimitive?.content ?: return@mapNotNull null
            val lfs = o["lfs"] as? JsonObject
            val size = lfs?.get("size")?.jsonPrimitive?.longOrNull ?: o["size"]?.jsonPrimitive?.longOrNull ?: 0L
            Entry(path, size, lfs?.get("oid")?.jsonPrimitive?.content.orEmpty())
        }
    }

    private val SPLIT = Regex("-\\d{5}-of-\\d{5}\\.gguf$", RegexOption.IGNORE_CASE)

    fun isVision(name: String): Boolean = name.contains("mmproj", ignoreCase = true)

    fun listing(repo: String, revision: String, files: List<Entry>): Listing {
        val gguf = files.filter { it.name.endsWith(".gguf", ignoreCase = true) }
        val vision = gguf.filter { isVision(it.name) }.sortedWith(compareBy({ visionRank(it.quant) }, { it.size }))
        val all = gguf.filter { !isVision(it.name) }
        val split = all.count { SPLIT.containsMatchIn(it.name) }
        val models = all.filter { !SPLIT.containsMatchIn(it.name) }.sortedBy { it.size }
        return Listing(repo, revision, models, vision, split, gguf.size)
    }

    /** Why this repository cannot give a model that reads pictures, in words; null when it can. */
    fun problem(l: Listing): String? = when {
        l.ggufCount == 0 ->
            "لا يحوي المستودع ملفات GGUF، والتطبيق يقرأ نماذج GGUF فقط (llama.cpp). مستودعات كوالكوم مثل qualcomm/Qwen3-4B تحوي روابط لنماذج مجمّعة مسبقًا لمحرك كوالكوم (QAIRT) لمعالجات محددة، ولا تعمل في llama.cpp. ابحث عن نسخة GGUF من النموذج نفسه."
        l.models.isEmpty() && l.splitModels > 0 ->
            "ملفات النموذج في هذا المستودع مقسّمة إلى أجزاء (…-00001-of-0000N.gguf)، والتطبيق ينزّل النموذج ملفًا واحدًا. اختر نسخة أصغر من ملف واحد."
        l.models.isEmpty() -> "لا يحوي المستودع إلا ملفات رؤية (mmproj)، ولا يوجد ملف النموذج نفسه."
        l.vision.isEmpty() ->
            "لا يوجد في المستودع ملف رؤية (mmproj): النموذج نصي ولا يقرأ الصور، فلا يصلح لاستخراج الترجمة. اختر نموذجًا يقرأ الصور (VL)، ومستودعه يحوي ملفًا اسمه يتضمّن «mmproj»."
        else -> null
    }

    /** The model file chosen first: the one the link pointed at, else Q4_0 (the type Qualcomm's NPU and GPU kernels favour), else Q4_K_M, else the smallest. */
    fun defaultModel(l: Listing, pasted: String?): Entry? =
        l.models.firstOrNull { pasted != null && it.path == pasted }
            ?: l.models.firstOrNull { it.quant.equals("Q4_0", true) }
            ?: l.models.firstOrNull { it.quant.equals("Q4_K_M", true) }
            ?: l.models.firstOrNull()

    /** F16 first: the vision encoder as published; BF16, then Q8_0, then the rest; F32 last (twice the size for nothing). */
    private fun visionRank(q: String): Int = when (q.uppercase()) {
        "F16" -> 0
        "BF16" -> 1
        "Q8_0" -> 2
        "F32" -> 9
        else -> 5
    }

    private val QUANT = Regex("(?i)(UD-)?(IQ[1-4]_[A-Z]+|Q[2-8]_K(_[A-Z]+)?|Q[2-8]_[0-9](_[A-Z]+)?|MXFP4|BF16|F16|F32)(?=[.-]|$)")

    fun quantOf(name: String): String = QUANT.findAll(name.removeSuffix(".gguf").removeSuffix(".GGUF")).lastOrNull()?.value?.uppercase().orEmpty()
}
