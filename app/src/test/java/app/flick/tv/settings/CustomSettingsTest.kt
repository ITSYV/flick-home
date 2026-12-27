package app.flick.tv.settings

import app.flick.tv.apps.ContinueMode
import app.flick.tv.backup.BackupManifest
import app.flick.tv.profiles.Profile
import app.flick.tv.profiles.ProfileSecurity
import app.flick.tv.screensaver.ScreensaverChoice
import app.flick.tv.screensaver.ScreensaverSource
import app.flick.tv.wallpaper.WallpaperSettings
import org.junit.Assert.*
import org.junit.Test

class CustomSettingsTest {
    private val settings = LauncherSettings(profiles = listOf(ProfileSecurity.protect(Profile("adult", "Adult"), "1234"),
        ProfileSecurity.protect(Profile("guest", "Guest", child = true, guest = true, allowedApps = listOf("com.nuvio.tv"),
            continueApps = mapOf("com.nuvio.tv" to ContinueMode.Own),
            screensaver = ScreensaverChoice(ScreensaverSource.Immich, "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0", "Natuur")), "4321")),
        activeProfileId = "adult", remoteButtons = mapOf("k:192" to "profiles", "k:193" to "com.netflix.ninja"))

    @Test fun everythingSurvivesARestart() { assertEquals(settings, SettingsCodec.readStored(SettingsCodec.write(settings))) }

    @Test fun backupsKeepPreferencesWithoutPins() {
        val text = BackupManifest.create(settings, WallpaperSettings(), { it }, { emptySet() }).encoded()
        assertFalse(text.contains("pinHash"))
        val restored = BackupManifest.parse(text).resolve(settings, null, { it }, false).settings
        assertEquals(settings.remoteButtons, restored.remoteButtons)
        assertEquals(settings.profiles[1].screensaver, restored.profiles[1].screensaver)
        assertEquals(settings.profiles[1].continueApps, restored.profiles[1].continueApps)
        assertTrue(restored.profiles[1].guest)
    }
    @Test fun damagedValuesAreDropped() {
        val json = SettingsCodec.write(settings).put("remoteButtons", org.json.JSONObject(mapOf("k:192" to "file:///x", "bad" to "profiles")))
        assertEquals(emptyMap<String, String>(), SettingsCodec.readStored(json).remoteButtons)
    }
}
