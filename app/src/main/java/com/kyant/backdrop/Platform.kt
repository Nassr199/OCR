// Vendored from Kyant0/AndroidLiquidGlass ("Backdrop", commit e09a0cb, 2026-12-02),
// Copyright Kyant, Apache License 2.0 (see NOTICE.md). Adapted for this app: Android only (the
// expect/actual split folded into Android code), Compose 1.7 and Kotlin 2.1 APIs.
package com.kyant.backdrop

import android.os.Build
import androidx.annotation.ChecksSdkIntAtLeast

@ChecksSdkIntAtLeast(Build.VERSION_CODES.S)
fun isRenderEffectSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * This app: Android 13+ and this device's shader compiler takes every shader of the library (each is
 * compiled once, at first use). Where one is refused (an older shader compiler: Robolectric's, or a
 * device's), the glass goes without its lens and shader highlights instead of failing.
 */
@ChecksSdkIntAtLeast(Build.VERSION_CODES.TIRAMISU)
fun isRuntimeShaderSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shadersCompile

private val shadersCompile: Boolean by lazy {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) false
    else runCatching {
        for (s in listOf(
            com.kyant.backdrop.internal.RoundedRectRefractionShaderString,
            com.kyant.backdrop.internal.RoundedRectRefractionWithDispersionShaderString,
            com.kyant.backdrop.internal.DefaultHighlightShaderString,
            com.kyant.backdrop.internal.AmbientHighlightShaderString,
            com.kyant.backdrop.catalog.utils.InteractiveHighlightShaderString
        )) android.graphics.RuntimeShader(s)
        true
    }.getOrDefault(false)
}
