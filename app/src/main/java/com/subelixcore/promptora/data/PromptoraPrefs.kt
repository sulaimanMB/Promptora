package com.subelixcore.promptora.data

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color

class PromptoraPrefs(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("promptora_prefs", Context.MODE_PRIVATE)

    // Mode: "floating" or "fullscreen"
    var playMode: String
        get() = prefs.getString("play_mode", "floating") ?: "floating"
        set(value) = prefs.edit().putString("play_mode", value).apply()

    // Appearance
    var bgColor: Int
        get() = prefs.getInt("bg_color", Color.parseColor("#0A0A0A"))
        set(value) = prefs.edit().putInt("bg_color", value).apply()

    var textColor: Int
        get() = prefs.getInt("text_color", Color.parseColor("#F5F5F5"))
        set(value) = prefs.edit().putInt("text_color", value).apply()

    // Reading controls
    var speed: Int
        get() = prefs.getInt("speed", 8)
        set(value) = prefs.edit().putInt("speed", value.coerceIn(1, 30)).apply()

    var fontSize: Int
        get() = prefs.getInt("font_size", 18)
        set(value) = prefs.edit().putInt("font_size", value.coerceIn(10, 60)).apply()

    var delaySeconds: Int
        get() = prefs.getInt("delay_seconds", 3)
        set(value) = prefs.edit().putInt("delay_seconds", value.coerceIn(0, 15)).apply()

    var lineSpacing: Float
        get() = prefs.getFloat("line_spacing", 1.2f)
        set(value) = prefs.edit().putFloat("line_spacing", value.coerceIn(1.0f, 2.5f)).apply()

    // Layout & mirroring
    var mirrored: Boolean
        get() = prefs.getBoolean("mirrored", false)
        set(value) = prefs.edit().putBoolean("mirrored", value).apply()

    var mirrorVertically: Boolean
        get() = prefs.getBoolean("mirror_vertically", false)
        set(value) = prefs.edit().putBoolean("mirror_vertically", value).apply()

    var centerText: Boolean
        get() = prefs.getBoolean("center_text", false)
        set(value) = prefs.edit().putBoolean("center_text", value).apply()

    var loopText: Boolean
        get() = prefs.getBoolean("loop_text", false)
        set(value) = prefs.edit().putBoolean("loop_text", value).apply()

    var tapToPlay: Boolean
        get() = prefs.getBoolean("tap_to_play", true)
        set(value) = prefs.edit().putBoolean("tap_to_play", value).apply()

    var hideTime: Boolean
        get() = prefs.getBoolean("hide_time", false)
        set(value) = prefs.edit().putBoolean("hide_time", value).apply()

    // Full screen mode
    var marginPercent: Int
        get() = prefs.getInt("margin_percent", 4)
        set(value) = prefs.edit().putInt("margin_percent", value.coerceIn(0, 25)).apply()

    var highlightHeightPercent: Int
        get() = prefs.getInt("highlight_height_percent", 30)
        set(value) = prefs.edit().putInt("highlight_height_percent", value.coerceIn(0, 80)).apply()

    var highlightPosition: Int
        get() = prefs.getInt("highlight_position", 40)
        set(value) = prefs.edit().putInt("highlight_position", value.coerceIn(0, 100)).apply()

    // 0 = auto, 1 = landscape, 2 = portrait, 3 = reverse_landscape, 4 = reverse_portrait
    var orientationMode: Int
        get() = prefs.getInt("orientation_mode", 0)
        set(value) = prefs.edit().putInt("orientation_mode", value).apply()

    // Floating window
    var hideControlsWhileScrolling: Boolean
        get() = prefs.getBoolean("hide_controls_scrolling", false)
        set(value) = prefs.edit().putBoolean("hide_controls_scrolling", value).apply()

    var floatingOpacityPercent: Int
        get() = prefs.getInt("floating_opacity", 85)
        set(value) = prefs.edit().putInt("floating_opacity", value.coerceIn(20, 100)).apply()

    var autoLaunchCamera: Boolean
        get() = prefs.getBoolean("auto_launch_camera", false)
        set(value) = prefs.edit().putBoolean("auto_launch_camera", value).apply()

    var floatingWidthPx: Int
        get() = prefs.getInt("floating_width_px", -1)
        set(value) = prefs.edit().putInt("floating_width_px", value).apply()

    var floatingHeightPx: Int
        get() = prefs.getInt("floating_height_px", -1)
        set(value) = prefs.edit().putInt("floating_height_px", value).apply()

    fun resetFloatingSize() {
        prefs.edit().remove("floating_width_px").remove("floating_height_px").apply()
    }

    fun savePreset() {
        prefs.edit()
            .putInt("preset_speed", speed)
            .putInt("preset_font_size", fontSize)
            .putInt("preset_delay", delaySeconds)
            .putFloat("preset_line_spacing", lineSpacing)
            .putInt("preset_bg_color", bgColor)
            .putInt("preset_text_color", textColor)
            .putInt("preset_opacity", floatingOpacityPercent)
            .putBoolean("preset_exists", true)
            .apply()
    }

    fun loadPreset(): Boolean {
        if (!prefs.getBoolean("preset_exists", false)) return false
        speed = prefs.getInt("preset_speed", speed)
        fontSize = prefs.getInt("preset_font_size", fontSize)
        delaySeconds = prefs.getInt("preset_delay", delaySeconds)
        lineSpacing = prefs.getFloat("preset_line_spacing", lineSpacing)
        bgColor = prefs.getInt("preset_bg_color", bgColor)
        textColor = prefs.getInt("preset_text_color", textColor)
        floatingOpacityPercent = prefs.getInt("preset_opacity", floatingOpacityPercent)
        return true
    }
}
