package app.flick.tv.appprofiles

/** Place on the screen, as a share of its width and height. */
internal data class Place(val left: Float = 0f, val top: Float = 0f, val right: Float = 0f, val bottom: Float = 0f)

/** One piece of an app's screen: its words, where it is, and how to press it when it is a button. */
internal class ScreenPart(val label: String, val place: Place = Place(), val press: (() -> Boolean)? = null)

/** An app's own "who is watching" screen. */
internal class AppProfileChooser private constructor(private val buttons: List<ScreenPart>) {
    val names: List<String> get() = buttons.map { it.label }.distinct()
    /** Two profiles with the same name cannot be told apart, so neither is pressed. */
    fun press(name: String): Boolean = buttons.filter { it.label.equals(name, ignoreCase = true) }.singleOrNull()?.press?.invoke() == true
    fun has(name: String) = buttons.count { it.label.equals(name, ignoreCase = true) } == 1

    companion object {
        private const val VTM = "be.vmma.vtm.zenderapp"
        // Only these apps are ever looked at.
        private val titles = mapOf(VTM to "wie kijkt er", "be.vrt.vrtnu" to "selecteer je profiel")
        private val management = listOf("toevoegen", "afmelden", "vul gegevens aan", "bewerken", "beheren", "instellingen", "uitloggen")
        fun supports(packageName: String) = packageName in titles
        fun validName(value: String) = value.isNotBlank() && value.length <= 100 && value.none(Char::isISOControl)

        fun find(packageName: String, screen: List<ScreenPart>): AppProfileChooser? {
            val title = titles[packageName] ?: return null
            if (screen.any { it.press == null && it.label.trim().lowercase().startsWith(title) }) return AppProfileChooser(people(screen))
            return if (packageName == VTM) profilePage(screen) else null
        }

        /** VTM GO also switches on its account page: the people stand above the button for its settings. */
        private fun profilePage(screen: List<ScreenPart>): AppProfileChooser? {
            fun button(name: String) = screen.find { it.press != null && it.label.trim().equals(name, ignoreCase = true) }
            val settings = button("Instellingen") ?: return null
            if (button("Uitloggen") == null) return null
            return AppProfileChooser(people(screen).filter { it.place.bottom <= settings.place.top && !it.inMenu() })
        }

        private fun people(screen: List<ScreenPart>) = screen.filter { part -> part.press != null && validName(part.label) &&
            management.none { it in part.label.lowercase() } }

        /**
         * VTM GO asks who is watching only after it was stopped completely. Otherwise its menu has a button for the
         * account page: the lowest one, set apart from the others. Its picture has no words to go by.
         */
        fun switchButton(packageName: String, screen: List<ScreenPart>): ScreenPart? {
            if (packageName != VTM) return null
            val menu = screen.filter { it.press != null && it.inMenu() }.sortedBy { it.place.top }
            if (menu.size < 6) return null
            val last = menu.last()
            return last.takeIf { it.place.top > .8f && it.place.top - menu[menu.size - 2].place.bottom > .05f }
        }

        private fun ScreenPart.inMenu() = place.right > 0f && place.left < .04f && place.right < .15f
    }
}
