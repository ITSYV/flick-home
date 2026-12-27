package app.flick.tv.appprofiles

import app.flick.tv.profiles.Profile
import app.flick.tv.settings.LauncherSettings
import app.flick.tv.settings.SettingsCodec
import org.junit.Assert.*
import org.junit.Test

class AppProfileChooserTest {
    private val pressed = mutableListOf<String>()
    private fun button(label: String, left: Int = 0, top: Int = 0, right: Int = 0, bottom: Int = 0) =
        ScreenPart(label, Place(left / 1920f, top / 1080f, right / 1920f, bottom / 1080f)) { pressed += label; true }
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

    // Places as measured in VTM GO: seven menu buttons, and the picture of the current profile below them.
    private val menu = (0..6).map { button("menu $it", 40, 270 + 80 * it, 104, 350 + 80 * it) } + button("", 40, 932, 108, 1000)
    private val home = menu + ScreenPart("Omerta") + button("Kijk nu", 136, 747, 323, 843) + button("Studio100", 1396, 1042, 1784, 1080)
    private val page = menu.dropLast(1) + button("Ouder", 40, 932, 108, 1000) + button("Ouder", 552, 159, 732, 401) + button("", 595, 459, 691, 555) +
        button("Gast", 764, 159, 944, 401) + button("kind", 976, 159, 1156, 401) + button("Kidsprofiel toevoegen", 1188, 159, 1368, 434) +
        button("Instellingen", 720, 565, 1200, 661) + button("Privacy-instellingen", 720, 845, 1200, 941) + button("Uitloggen", 720, 955, 1200, 1051)

    @Test fun vtmGoIsSwitchedThroughItsOwnMenu() {
        val app = "be.vmma.vtm.zenderapp"
        assertNull(AppProfileChooser.find(app, home))
        assertEquals("", AppProfileChooser.switchButton(app, home)?.label)
        val chooser = requireNotNull(AppProfileChooser.find(app, page))
        assertEquals(listOf("Ouder", "Gast", "kind"), chooser.names)
        assertTrue(chooser.press("Ouder"))
        assertFalse(chooser.press("Uitloggen"))
        assertEquals(listOf("Ouder"), pressed)
    }

    @Test fun noMenuButtonIsGuessed() {
        val app = "be.vmma.vtm.zenderapp"
        assertNull(AppProfileChooser.switchButton(app, menu.dropLast(1)))
        assertNull(AppProfileChooser.switchButton(app, vtm))
        assertNull(AppProfileChooser.switchButton("be.vrt.vrtnu", home))
    }

    @Test fun couplingsAreSavedForKnownAppsOnly() {
        val profile = Profile("home", "Home", appProfiles = mapOf("be.vrt.vrtnu" to "Ouder", "com.other" to "x"))
        val saved = SettingsCodec.read(SettingsCodec.write(LauncherSettings(profiles = listOf(profile), activeProfileId = "home")))
        assertEquals(mapOf("be.vrt.vrtnu" to "Ouder"), saved.profiles.single().appProfiles)
    }
}
