package app.flick.tv.appprofiles

/** One piece of an app's screen: its words, and how to press it when it is a button. */
internal class ScreenPart(val label: String, val press: (() -> Boolean)? = null)

/** An app's own "who is watching" screen. */
internal class AppProfileChooser private constructor(private val buttons: List<ScreenPart>) {
    val names: List<String> get() = buttons.map { it.label }.distinct()
    /** Two profiles with the same name cannot be told apart, so neither is pressed. */
    fun press(name: String): Boolean = buttons.filter { it.label.equals(name, ignoreCase = true) }.singleOrNull()?.press?.invoke() == true
    fun has(name: String) = buttons.count { it.label.equals(name, ignoreCase = true) } == 1

    companion object {
        // Only these apps are ever looked at, and only on the screen with this title.
        private val titles = mapOf(
            "be.vmma.vtm.zenderapp" to "wie kijkt er",
            "be.vrt.vrtnu" to "selecteer je profiel",
        )
        private val management = listOf("toevoegen", "afmelden", "vul gegevens aan", "bewerken", "beheren")
        fun supports(packageName: String) = packageName in titles
        fun validName(value: String) = value.isNotBlank() && value.length <= 100 && value.none(Char::isISOControl)

        fun find(packageName: String, screen: List<ScreenPart>): AppProfileChooser? {
            val title = titles[packageName] ?: return null
            if (screen.none { it.press == null && it.label.trim().lowercase().startsWith(title) }) return null
            return AppProfileChooser(screen.filter { part -> part.press != null && validName(part.label) &&
                management.none { it in part.label.lowercase() } })
        }
    }
}
