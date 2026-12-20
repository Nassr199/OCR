package com.abdulrahman.hardsubocr.core

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 3.0.50: a device that loads the model but cannot read with it (3.0.49 on Hexagon v85: "ggml-hex: fastrpc_mmap
 * failed" at every picture) no longer fails the job: the picture is read again on the CPU, and the job stays there.
 */
class LocalFallbackTest {

    private class Host(val deviceFails: String?) : LocalModelHost {
        val loads = ArrayList<String>()
        var loaded = ""
        override suspend fun load(config: LlmNative.Config): Result<String> {
            loads.add(config.device)
            loaded = if (config.device == "cpu") "CPU (test)" else "HTP0"
            return Result.success(loaded)
        }
        override suspend fun read(image: ByteArray, prompt: String, maxTokens: Int, thinkOff: Boolean): Result<LlmNative.Answer> =
            if (loaded == "HTP0" && deviceFails != null) Result.failure(RuntimeException(deviceFails))
            else Result.success(LlmNative.Answer("مرحبًا بكم", 80, 100, 5, 10, 5, LlmNative.FINISH_STOP))
        override fun cancel() {}
    }

    private val cfg = LlmNative.Config("m.gguf", "mm.gguf", 4, 4096, 0, 0, device = "npu")
    private val img = PreparedImage(ByteArray(1), "image/png", 1, 1, "a")

    @Test
    fun aDeviceErrorGoesOnOnTheCpu() = runBlocking {
        val host = Host("llama.cpp: ggml-hex: fastrpc_mmap failed (see log for details)")
        val r = LocalDeviceRunner(cfg, host)
        assertEquals("مرحبًا بكم", r.read(img, "p", 64).text)
        assertTrue(r.device.startsWith("CPU"))
        assertTrue(r.fellBack!!.startsWith("المعالج العصبي"))
        r.read(img, "p", 64)
        assertEquals(listOf("npu", "cpu", "cpu"), host.loads)   // the rest of the job stays on the CPU
    }

    @Test
    fun aDeviceThatReadsStaysOnTheDevice() = runBlocking {
        val host = Host(null)
        val r = LocalDeviceRunner(cfg, host)
        r.read(img, "p", 64)
        assertEquals("HTP0", r.device)
        assertNull(r.fellBack)
    }

    @Test
    fun aModelErrorIsNotADeviceError() {
        assertTrue(LocalDeviceRunner.isDeviceError("ggml-hex: fastrpc_mmap failed"))
        assertTrue(LocalDeviceRunner.isDeviceError("ggml_opencl: clEnqueueNDRangeKernel error"))
        // a load that failed on the device names it first (llm_engine.cpp)
        assertTrue(LocalDeviceRunner.isDeviceError("تعذّر تحميل النموذج المحلي: HTP0: the context could not be made"))
        assertTrue(LocalDeviceRunner.isDeviceError("تعذّر تحميل النموذج المحلي: GPUOpenCL: the context could not be made"))
        assertTrue(!LocalDeviceRunner.isDeviceError("the picture could not be read"))
    }
}
