package com.abdulrahman.hardsubocr.ui

import android.app.Activity
import android.content.ContextWrapper
import android.hardware.display.DisplayManager
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.view.Display
import android.view.View
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider

/**
 * 3.0.45: the screen at its full refresh rate while the app is on it.
 *
 * Nothing in the app asked for a rate, so the phone chose one from what it saw: Android's frame-rate heuristics
 * (and many phones' own policies) judge an app by how often it hands the screen a new picture, so an app that
 * draws only now and then, or that shows a video at 24 or 30 frames a second, can be judged to need 60 Hz; a
 * touch lifts the screen to its top rate for a moment, and it falls again. Android 15's views vote for a rate when they draw,
 * "normal" (about 60 Hz) unless they say otherwise, and Compose before 1.9 does not say. On a 120 or 144 Hz
 * screen that is the jolt between a touch and the motion that follows it, and a video open in the editor made it
 * last. Asked for here, in the two ways Android gives an app:
 *  - the window asks for the display's fastest mode at the size it shows now ([android.view.WindowManager.LayoutParams.preferredDisplayModeId], Android 6 and later): the rate the phone keeps while the app's window is on top;
 *  - on Android 15 and later, the window's Compose view votes "high" each time it draws
 *    ([View.setRequestedFrameRate] with [View.REQUESTED_FRAME_RATE_CATEGORY_HIGH]), so a screen that adapts its rate
 *    to what is drawn (adaptive refresh rate) goes to its top rate while anything moves, and rests when nothing does.
 * Always on, nothing to set. A phone set by its owner to 60 Hz, or saving battery, or too warm, keeps its limit: an
 * app's request is a preference the system weighs, not an order.
 */
object ScreenRate {
    /** The display's fastest mode at the resolution it shows now (its current mode when none is faster). */
    fun fastest(display: Display): Display.Mode {
        val now = display.mode
        var best = now
        for (m in display.supportedModes) {
            if (m.physicalWidth == now.physicalWidth && m.physicalHeight == now.physicalHeight && m.refreshRate > best.refreshRate) best = m
        }
        return best
    }

    /** The window [view] is drawn in: a dialog's own, or its activity's. */
    fun windowOf(view: View): Window? {
        (view.parent as? DialogWindowProvider)?.let { return it.window }
        var c = view.context
        while (c is ContextWrapper) {
            if (c is Activity) return c.window
            c = c.baseContext
        }
        return null
    }

    /** Asks for the fastest mode on [window]; only when that changes what the window asks for. */
    fun apply(window: Window, display: Display?) {
        val want = if (display != null) fastest(display).modeId else 0
        val lp = window.attributes
        if (lp.preferredDisplayModeId == want) return
        lp.preferredDisplayModeId = want
        window.attributes = lp
    }
}

/**
 * The window this is composed in at the screen's full rate, always (see [ScreenRate]): asked when composed, again
 * when the screen's size or orientation changes, and again whenever the display itself changes (a mode switched,
 * a resolution changed in the phone's settings), so a request the system dropped is made anew. Nothing to set and
 * nothing shown: it works in the background. In the activity and in each dialog, which is a window of its own.
 */
@Composable
fun ScreenRateEffect() {
    val view = LocalView.current
    val config = LocalConfiguration.current
    DisposableEffect(view, config.orientation, config.screenWidthDp, config.screenHeightDp, config.densityDpi) {
        val ask = {
            runCatching {
                ScreenRate.windowOf(view)?.let { ScreenRate.apply(it, view.display) }
                if (Build.VERSION.SDK_INT >= 35) view.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
            }
            Unit
        }
        ask()
        val displays = view.context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) {}
            override fun onDisplayRemoved(displayId: Int) {}
            // asks only when what it would ask differs from what the window asks now (ScreenRate.apply): no loop
            override fun onDisplayChanged(displayId: Int) { if (displayId == view.display?.displayId) ask() }
        }
        runCatching { displays?.registerDisplayListener(listener, Handler(Looper.getMainLooper())) }
        onDispose { runCatching { displays?.unregisterDisplayListener(listener) } }
    }
}
