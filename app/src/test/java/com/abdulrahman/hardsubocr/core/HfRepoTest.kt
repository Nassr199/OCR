package com.abdulrahman.hardsubocr.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 3.0.49: a Hugging Face repository turned into the model to download, or the reason it cannot be one. */
class HfRepoTest {

    private fun file(path: String, size: Long, sha: String = "") =
        """{"type":"file","path":"$path","size":$size""" + (if (sha.isNotEmpty()) ""","lfs":{"oid":"$sha","size":$size}""" else "") + "}"

    /** As unsloth/Qwen3-VL-8B-Instruct-GGUF answered (Dec 2026), shortened. */
    private val vl = "[" + listOf(
        file(".gitattributes", 3416), file("README.md", 9037),
        file("Qwen3-VL-8B-Instruct-BF16.gguf", 16388045408, "7159768f"),
        file("Qwen3-VL-8B-Instruct-Q4_0.gguf", 4787333984, "9c9a8c07"),
        file("Qwen3-VL-8B-Instruct-Q4_K_M.gguf", 5027785568, "108e7ff9"),
        file("Qwen3-VL-8B-Instruct-UD-Q4_K_XL.gguf", 5148699488, "e3d1a6e8"),
        file("Qwen3-VL-8B-Instruct-Q2_K.gguf", 3281734496, "28d31805"),
        file("mmproj-BF16.gguf", 1162569280, "6516bb64"),
        file("mmproj-F16.gguf", 1159030336, "d406d03e"),
        file("mmproj-F32.gguf", 2305574464, "1b9824e7"),
        """{"type":"directory","path":"original","size":0}"""
    ).joinToString(",") + "]"

    @Test
    fun linksAndNamesGiveTheRepository() {
        assertEquals("unsloth/Qwen3-VL-8B-Instruct-GGUF" to "main", HfRepo.parse("unsloth/Qwen3-VL-8B-Instruct-GGUF"))
        assertEquals("unsloth/Qwen3-VL-8B-Instruct-GGUF" to "main", HfRepo.parse("https://huggingface.co/unsloth/Qwen3-VL-8B-Instruct-GGUF/tree/main"))
        assertEquals("org/m" to "abc123", HfRepo.parse("https://huggingface.co/org/m/blob/abc123/x-Q4_0.gguf?download=true"))
        assertEquals("org/m" to "main", HfRepo.parse("hf.co/org/m"))
        assertNull(HfRepo.parse("https://huggingface.co/datasets/a/b"))
        assertNull(HfRepo.parse("just-a-name"))
        assertEquals("sub/x-Q4_0.gguf", HfRepo.pastedFile("https://huggingface.co/org/m/resolve/main/sub/x-Q4_0.gguf?download=true"))
        assertEquals("https://huggingface.co/org/m/resolve/main/sub/a%20b.gguf", HfRepo.fileUrl("org/m", "main", "sub/a b.gguf"))
    }

    @Test
    fun aVisionRepositoryGivesItsModelsAndTheF16VisionFile() {
        val l = HfRepo.listing("unsloth/Qwen3-VL-8B-Instruct-GGUF", "main", HfRepo.entries(vl))
        assertNull(HfRepo.problem(l))
        assertEquals(5, l.models.size)
        assertEquals("Qwen3-VL-8B-Instruct-Q2_K.gguf", l.models.first().name)   // smallest first
        assertEquals("mmproj-F16.gguf", l.vision.first().name)
        assertEquals("mmproj-F32.gguf", l.vision.last().name)
        assertEquals("Q4_0", HfRepo.defaultModel(l, null)!!.quant)
        assertEquals("d406d03e", l.vision.first().sha256)
        assertEquals("UD-Q4_K_XL", HfRepo.quantOf("Qwen3-VL-8B-Instruct-UD-Q4_K_XL.gguf"))
        assertEquals("Q4_K_M", HfRepo.defaultModel(l, "Qwen3-VL-8B-Instruct-Q4_K_M.gguf")!!.quant)
    }

    @Test
    fun aRepositoryWithoutGgufIsExplained() {
        // qualcomm/Qwen3-4B: links to pre-compiled NPU bundles, no weights
        val l = HfRepo.listing("qualcomm/Qwen3-4B", "main", HfRepo.entries("[" + listOf(file("LICENSE", 114), file("README.md", 17200), file("release_assets.json", 6200)).joinToString(",") + "]"))
        val p = HfRepo.problem(l)
        assertNotNull(p)
        assertTrue(p!!.contains("GGUF"))
    }

    @Test
    fun aTextModelIsExplained() {
        val l = HfRepo.listing("unsloth/Qwen3-4B-GGUF", "main", HfRepo.entries("[" + file("Qwen3-4B-Q4_0.gguf", 2370000000, "aa") + "]"))
        assertTrue(HfRepo.problem(l)!!.contains("mmproj"))
    }

    @Test
    fun splitModelsAreLeftOut() {
        val l = HfRepo.listing("o/r", "main", HfRepo.entries("[" + listOf(
            file("big-Q8_0-00001-of-00002.gguf", 5), file("big-Q8_0-00002-of-00002.gguf", 5), file("mmproj-F16.gguf", 3)
        ).joinToString(",") + "]"))
        assertEquals(2, l.splitModels)
        assertTrue(HfRepo.problem(l)!!.contains("مقسّمة"))
    }
}
