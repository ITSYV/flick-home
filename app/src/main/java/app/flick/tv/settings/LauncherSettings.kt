package app.flick.tv.settings

import app.flick.tv.profiles.Profile
import app.flick.tv.profiles.ProfileStartup
import app.flick.tv.weather.WeatherLocation
import app.flick.tv.themes.AppearanceSettings

enum class NavigationSound { Soft, System, Off }

data class LauncherSettings(
    val largeText: Boolean = false, val compactTiles: Boolean = true,
    val showHomeAssistant: Boolean = true, val showSettings: Boolean = true, val showWallpaper: Boolean = true,
    val showWeather: Boolean = true, val clock24: Boolean = true, val showContinue: Boolean = true,
    val navigationSound: NavigationSound = NavigationSound.Soft,
    val weatherLocation: WeatherLocation? = null,
    val favorites: List<String>? = null, val removedContinue: Set<String> = emptySet(),
    val profiles: List<Profile> = listOf(Profile("home", "Home")), val activeProfileId: String = "home",
    val profileStartup: ProfileStartup? = null,
    val appearance: AppearanceSettings = AppearanceSettings(),
    /** Remote button id to a launcher target: the profile chooser or an app package. */
    val remoteButtons: Map<String, String> = emptyMap(),
    /** Google TV ignores the chosen home app, so the button service opens this launcher instead. */
    val takeOverHome: Boolean = true,
)
