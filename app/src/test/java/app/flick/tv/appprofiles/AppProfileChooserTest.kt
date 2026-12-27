package app.flick.tv.appprofiles

import app.flick.tv.profiles.Profile
import app.flick.tv.settings.LauncherSettings
import app.flick.tv.settings.SettingsCodec
import org.junit.Assert.*
import org.junit.Test

class AppProfileChooserTest {
    private val pressed = mutableListOf<String>()
    private fun button(label: String) = ScreenPart(label) { pressed += label; true }
    private val vtm = listOf(ScreenPart("Wie kijkt er?"), button("Ouder"), button(""), button("kind"), button("Kijkprofiel toevoegen"))
    private val vrt = listOf(ScreenPart("Selecteer je profiel"), button("Ouder"), button("Kind 1, kind van Ouder"),
        button("VRT-profiel toevoegen"), button("Kidsprofiel toevoegen"), button("Een profiel afmelden"), button("Vul gegevens aan"))

    @Test fun onlyRealProfilesAreOffered() {
        assertEquals(listOf("Ouder", "kind"), AppProfileChooser.find("be.vmma.vtm.zenderapp", vtm)?.names)
        assertEquals(listOf("Ouder", "Kind 1, kind van Ouder"), AppProfileChooser.find("be.vrt.vrtnu", vrt)?.names)
    }

    @Test fun exactlyTheWantedProfileIsPressed() {
        val chooser = requireNotNull(AppProfileChooser.find("be.vrt.vrtnu", vrt))
        assertTrue(chooser.press("Kind 1, kind van Ouder"))
        assertFalse(chooser.press("Kind 1"))
        assertEquals(listOf("Kind 1, kind van Ouder"), pressed)
    }

    @Test fun equalNamesAreNeverGuessed() {
        val chooser = requireNotNull(AppProfileChooser.find("be.vmma.vtm.zenderapp", vtm + button("Kind")))
        assertFalse(chooser.has("kind"))
        assertFalse(chooser.press("kind"))
    }

    @Test fun otherScreensAndAppsAreLeftAlone() {
        assertNull(AppProfileChooser.find("be.vmma.vtm.zenderapp", vtm.drop(1)))
        assertNull(AppProfileChooser.find("be.vmma.vtm.zenderapp", listOf(button("Wie kijkt er?"), button("Ouder"))))
        assertNull(AppProfileChooser.find("com.netflix.ninja", vtm))
    }

    @Test fun couplingsAreSavedForKnownAppsOnly() {
        val profile = Profile("home", "Home", appProfiles = mapOf("be.vrt.vrtnu" to "Ouder", "com.other" to "x"))
        val saved = SettingsCodec.read(SettingsCodec.write(LauncherSettings(profiles = listOf(profile), activeProfileId = "home")))
        assertEquals(mapOf("be.vrt.vrtnu" to "Ouder"), saved.profiles.single().appProfiles)
    }
}
