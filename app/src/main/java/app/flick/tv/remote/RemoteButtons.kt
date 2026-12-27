package app.flick.tv.remote

import android.view.KeyEvent
import app.flick.tv.settings.SettingsCodec

/** Buttons without an Android key code still carry a scan code, so either one can identify a button. */
internal object RemoteButtons {
    const val PROFILES = "profiles"
    const val MAX_BUTTONS = 24
    private val keyPattern = Regex("[ks]:[0-9]{1,6}")

    /** Keys that move through or leave the interface stay with Android. */
    private val reserved = setOf(
        KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
        KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_SLEEP, KeyEvent.KEYCODE_WAKEUP,
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE,
    )

    fun id(keyCode: Int, scanCode: Int): String? = when {
        keyCode in reserved -> null
        keyCode != KeyEvent.KEYCODE_UNKNOWN -> "k:$keyCode"
        scanCode > 0 -> "s:$scanCode"
        else -> null
    }

    fun validId(value: String) = keyPattern.matches(value)
    fun validTarget(value: String) = value == PROFILES || SettingsCodec.validPackageName(value)

    fun label(id: String): String {
        val code = id.substringAfter(':').toIntOrNull() ?: return id
        if (id.startsWith("s:")) return "Button (scan code $code)"
        return KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").lowercase().replace('_', ' ')
            .replaceFirstChar(Char::uppercase)
    }
}
