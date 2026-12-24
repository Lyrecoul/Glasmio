package io.github.neoruaa.glasmio.glass.render

import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowManager
import androidx.annotation.RestrictTo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView

/** Current window refresh-rate preference, display report, and optional API 35 view frame-rate hint. */
data class GlassFrameRateState(
    val maxFrameRate: Float,
    val displayRefreshRate: Float?,
    val requestedViewFrameRate: Float?,
)

/**
 * Applies a host-owned refresh-rate cap to [window].
 *
 * Pass `0f` to restore default uncapped behavior. Values in `1f..240f` set
 * `WindowManager.LayoutParams.preferredRefreshRate` and, on Android 15 (API 35)+, disable
 * touch-boost overrides and request the matching frame rate on the window's decor view.
 */
fun configureGlassFrameRate(
    window: Window,
    maxFrameRate: Float,
): GlassFrameRateState {
    require(maxFrameRate.isFinite() && (maxFrameRate == 0f || maxFrameRate in 1f..240f)) {
        "maxFrameRate must be zero (uncapped) or finite and in [1, 240]."
    }
    val params = window.attributes
    if (params.preferredRefreshRate != maxFrameRate) {
        params.preferredRefreshRate = maxFrameRate
        window.attributes = params
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        window.setFrameRateBoostOnTouchEnabled(maxFrameRate == 0f)
        window.peekDecorView()?.setRequestedFrameRate(
            if (maxFrameRate > 0f) maxFrameRate else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT,
        )
    }
    return readGlassFrameRate(window)
}

/** Reads the currently configured frame-rate policy and active display refresh rate for [window]. */
fun readGlassFrameRate(window: Window): GlassFrameRateState {
    val display = window.peekDecorView()?.display ?: runCatching { window.context.display }.getOrNull()
    val refreshRate = display?.refreshRate?.takeIf { it.isFinite() && it > 0f }
    val requested = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        window.peekDecorView()?.requestedFrameRate
    } else null
    return GlassFrameRateState(
        maxFrameRate = window.attributes.preferredRefreshRate,
        displayRefreshRate = refreshRate,
        requestedViewFrameRate = requested,
    )
}

/**
 * Mirrors [hostView]'s preferred refresh rate (and API 35+ frame-rate boost / view frame-rate hint)
 * onto a modal [Dialog] or [Popup] overlay window.
 */
@RestrictTo(RestrictTo.Scope.LIBRARY_GROUP)
@Composable
fun SyncOverlayWindowFrameRate(
    hostView: View,
    dialogWindow: Window? = null,
) {
    val overlayView = LocalView.current
    val hostRoot = hostView.rootView
    val hostAttributes = hostRoot.layoutParams as? WindowManager.LayoutParams
    val hostPreferredRefreshRate = hostAttributes?.preferredRefreshRate ?: 0f
    val hostBoostOnTouch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        hostAttributes?.frameRateBoostOnTouchEnabled ?: true
    } else true
    val hostRequestedFrameRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
        hostRoot.requestedFrameRate
    } else Float.NaN
    DisposableEffect(
        overlayView,
        hostView,
        dialogWindow,
        hostPreferredRefreshRate,
        hostBoostOnTouch,
        hostRequestedFrameRate,
    ) {
        fun apply() {
            val currentRoot = hostView.rootView
            val currentAttributes = (currentRoot.layoutParams as? WindowManager.LayoutParams) ?: hostAttributes
            val targetRefreshRate = currentAttributes?.preferredRefreshRate ?: hostPreferredRefreshRate
            val targetBoostOnTouch = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                currentAttributes?.frameRateBoostOnTouchEnabled ?: hostBoostOnTouch
            } else true
            val targetRequestedRate = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                currentRoot.requestedFrameRate
            } else Float.NaN
            if (dialogWindow != null) {
                val params = dialogWindow.attributes
                var changed = false
                if (params.preferredRefreshRate != targetRefreshRate) {
                    params.preferredRefreshRate = targetRefreshRate
                    changed = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    if (params.frameRateBoostOnTouchEnabled != targetBoostOnTouch) {
                        params.frameRateBoostOnTouchEnabled = targetBoostOnTouch
                        changed = true
                    }
                    dialogWindow.peekDecorView()?.setRequestedFrameRate(targetRequestedRate)
                }
                if (changed) dialogWindow.attributes = params
                return
            }
            val root = overlayView.rootView
            val params = root.layoutParams as? WindowManager.LayoutParams
            if (root !== currentRoot && root.isAttachedToWindow && params != null) {
                var changed = false
                if (params.preferredRefreshRate != targetRefreshRate) {
                    params.preferredRefreshRate = targetRefreshRate
                    changed = true
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                    if (params.frameRateBoostOnTouchEnabled != targetBoostOnTouch) {
                        params.frameRateBoostOnTouchEnabled = targetBoostOnTouch
                        changed = true
                    }
                    root.setRequestedFrameRate(targetRequestedRate)
                }
                if (changed) {
                    root.context.getSystemService(WindowManager::class.java)?.updateViewLayout(root, params)
                }
            }
        }
        if (dialogWindow != null || overlayView.isAttachedToWindow || overlayView.rootView.isAttachedToWindow) {
            apply()
        }
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { apply() }
            override fun onViewDetachedFromWindow(v: View) = Unit
        }
        overlayView.addOnAttachStateChangeListener(listener)
        onDispose {
            overlayView.removeOnAttachStateChangeListener(listener)
        }
    }
}
