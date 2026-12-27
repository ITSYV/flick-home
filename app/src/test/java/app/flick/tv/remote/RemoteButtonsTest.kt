package app.flick.tv.remote

import android.view.KeyEvent
import org.junit.Assert.*
import org.junit.Test

class RemoteButtonsTest {
    @Test fun navigationKeysCannotBeTaken() {
        listOf(KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_POWER)
            .forEach { assertNull(RemoteButtons.id(it, 12)) }
    }
    @Test fun appButtonsAreIdentifiedByKeyOrScanCode() {
        assertEquals("k:192", RemoteButtons.id(KeyEvent.KEYCODE_BUTTON_5, 400))
        assertEquals("s:425", RemoteButtons.id(KeyEvent.KEYCODE_UNKNOWN, 425))
        assertNull(RemoteButtons.id(KeyEvent.KEYCODE_UNKNOWN, 0))
    }
    @Test fun storedValuesAreChecked() {
        assertTrue(RemoteButtons.validId("k:192")); assertFalse(RemoteButtons.validId("x:1"))
        assertTrue(RemoteButtons.validTarget("profiles")); assertTrue(RemoteButtons.validTarget("com.nuvio.tv"))
        assertFalse(RemoteButtons.validTarget("intent:#x"))
    }
}
