package cz.pajinka.a16look

/** Čisté generátory shell příkazů (bez Androidu, aby šly testovat). */
object Commands {
    val styles = listOf("EXPRESSIVE", "VIBRANT", "TONAL_SPOT", "SPRITZ", "FRUIT_SALAD", "RAINBOW")

    val iconShapes = listOf("circle", "roundedrect", "squircle", "teardrop", "vessel", "hexagon", "pebble")

    /** hex = 6 znaků RRGGBB bez #. */
    fun palette(hex: String, style: String): String {
        require(Regex("[0-9A-Fa-f]{6}").matches(hex)) { "bad color: $hex" }
        require(style in styles) { "bad style: $style" }
        val json = """{"android.theme.customization.color_source":"preset",""" +
            """"android.theme.customization.system_palette":"$hex",""" +
            """"android.theme.customization.accent_color":"$hex",""" +
            """"android.theme.customization.theme_style":"$style",""" +
            """"_applied_timestamp_":${System.currentTimeMillis()}}"""
        return "settings put secure theme_customization_overlay_packages '$json'"
    }

    const val PALETTE_RESET = "settings delete secure theme_customization_overlay_packages"

    fun night(mode: String): String {
        require(mode in listOf("yes", "no", "auto")) { "bad mode: $mode" }
        return "cmd uimode night $mode"
    }

    fun animations(scale: Float): String =
        listOf("window_animation_scale", "transition_animation_scale", "animator_duration_scale")
            .joinToString(" ; ") { "settings put global $it $scale" }

    fun fontScale(scale: Float) = "settings put system font_scale $scale"

    fun blur(on: Boolean) = "settings put global disable_window_blurs ${if (on) 0 else 1}"

    /** Vypne všechny tvary a zapne jeden; chybějící overlaye na daném ROMu jen vypíšou chybu. */
    fun iconShape(shape: String): String {
        require(shape in iconShapes) { "bad shape: $shape" }
        val off = iconShapes.filter { it != shape }
            .joinToString(" ; ") { "cmd overlay disable --user current com.android.theme.icon.$it" }
        return "$off ; cmd overlay enable --user current com.android.theme.icon.$shape"
    }

    /** Překryv + notifikace pro službu ovládacího centra; Shizuku je uděluje za nás. */
    fun grantOverlay(pkg: String): String {
        require(Regex("[A-Za-z0-9_.]+").matches(pkg)) { "bad pkg: $pkg" }
        return "appops set $pkg SYSTEM_ALERT_WINDOW allow ; pm grant $pkg android.permission.POST_NOTIFICATIONS"
    }

    const val READ_STATE = "echo wifi=\$(settings get global wifi_on) ; echo bt=\$(settings get global bluetooth_on) ; " +
        "echo data=\$(settings get global mobile_data) ; echo air=\$(settings get global airplane_mode_on) ; " +
        "echo rot=\$(settings get system accelerometer_rotation) ; echo dnd=\$(settings get global zen_mode) ; " +
        "echo night=\$(cmd uimode night)"

    fun parseState(out: String): Map<String, Boolean> = out.lines().mapNotNull { l ->
        val p = l.split("=", limit = 2)
        if (p.size != 2) return@mapNotNull null
        p[0] to when (p[0]) {
            "night" -> p[1].contains("yes")
            "dnd" -> p[1] !in listOf("0", "null")
            else -> p[1] == "1"
        }
    }.toMap()

    val RESET_ALL = listOf(PALETTE_RESET, animations(1.0f), fontScale(1.0f), night("auto"), blur(true))
        .joinToString(" ; ")
}
