package io.github.neoruaa.glasmio.sample

import android.content.Context
import io.github.neoruaa.glasmio.core.DefaultGlassDiffusion
import io.github.neoruaa.glasmio.core.GlassQuality
import io.github.neoruaa.glasmio.core.normalizeGlassDiffusion

/** Host settings survive a fresh process; component examples keep their own local state. */
internal data class DemoPreferences(
    val dark: Boolean,
    val reduceTransparency: Boolean = false,
    val glassDiffusion: Float = DefaultGlassDiffusion,
    val hdrEffects: Boolean = false,
    val fpsCounter: Boolean = false,
    val rtl: Boolean = false,
    val separateNavigationItem: Boolean = true,
    val alwaysExpandNavigationBar: Boolean = false,
    val glassQuality: GlassQuality = GlassQuality.Full,
    val cjkTypesetting: Boolean = false,
) {
    val hdrOutput: Boolean get() = hdrEffects && !reduceTransparency

    fun save(context: Context, synchronous: Boolean = true) {
        // Complete the small settings write synchronously before a new Activity/process reads its output mode.
        val editor = context.getSharedPreferences(StoreName, Context.MODE_PRIVATE).edit()
            .putBoolean("dark", dark)
            .putBoolean("reduceTransparency", reduceTransparency)
            .putFloat("glassDiffusion", normalizeGlassDiffusion(glassDiffusion))
            .putBoolean("hdrEffects", hdrEffects)
            .putBoolean("fpsCounter", fpsCounter)
            .putBoolean("rtl", rtl)
            .putBoolean("separateNavigationItem", separateNavigationItem)
            .putBoolean("alwaysExpandNavigationBar", alwaysExpandNavigationBar)
            .putString("glassQuality", glassQuality.name)
            .putBoolean("cjkTypesetting", cjkTypesetting)
        if (synchronous) editor.commit() else editor.apply()
    }

    companion object {
        private const val StoreName = "demo-settings"

        fun load(context: Context, systemDark: Boolean): DemoPreferences {
            val values = context.getSharedPreferences(StoreName, Context.MODE_PRIVATE)
            val savedQuality = values.getString("glassQuality", null)
            return DemoPreferences(
                dark = values.getBoolean("dark", systemDark),
                reduceTransparency = values.getBoolean("reduceTransparency", false),
                glassDiffusion = normalizeGlassDiffusion(values.getFloat("glassDiffusion", DefaultGlassDiffusion)),
                hdrEffects = values.getBoolean("hdrEffects", false),
                fpsCounter = values.getBoolean("fpsCounter", false),
                rtl = values.getBoolean("rtl", false),
                separateNavigationItem = values.getBoolean("separateNavigationItem", true),
                alwaysExpandNavigationBar = values.getBoolean("alwaysExpandNavigationBar", false),
                glassQuality = GlassQuality.entries.firstOrNull { it.name == savedQuality } ?: GlassQuality.Full,
                cjkTypesetting = values.getBoolean("cjkTypesetting", false),
            )
        }
    }
}
