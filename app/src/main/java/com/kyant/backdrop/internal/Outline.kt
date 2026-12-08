// Vendored from Kyant0/AndroidLiquidGlass ("Backdrop", commit e09a0cb, 2026-12-02),
// Copyright Kyant, Apache License 2.0 (see NOTICE.md). Adapted for this app: Android only (the
// expect/actual split folded into Android code), Compose 1.7 and Kotlin 2.1 APIs.
package com.kyant.backdrop.internal

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path

internal fun Canvas.clipOutline(outline: Outline, path: Path?) {
    when (outline) {
        is Outline.Rectangle -> clipRect(outline.rect)
        is Outline.Rounded -> {
            path!!.rewind()
            path.addRoundRect(outline.roundRect)
            clipPath(path)
        }

        is Outline.Generic -> clipPath(outline.path)
    }
}
