// Vendored from Kyant0/AndroidLiquidGlass ("Backdrop", commit e09a0cb, 2026-12-02),
// Copyright Kyant, Apache License 2.0 (see NOTICE.md). Adapted for this app: Android only (the
// expect/actual split folded into Android code), Compose 1.7 and Kotlin 2.1 APIs.
package com.kyant.backdrop.internal

import android.graphics.BlurMaskFilter
import androidx.compose.ui.graphics.Paint
import com.kyant.backdrop.RuntimeShader
import com.kyant.backdrop.asAndroidRuntimeShader

internal fun Paint.blur(radius: Float) {
    this.asFrameworkPaint().maskFilter =
        if (radius > 0f) BlurMaskFilter(radius, BlurMaskFilter.Blur.NORMAL)
        else null
}

internal fun Paint.setRuntimeShader(runtimeShader: RuntimeShader?) {
    this.asFrameworkPaint().shader = runtimeShader?.asAndroidRuntimeShader()
}
