package app.flick.tv.screensaver

import app.flick.tv.profiles.Profile

internal object ScreensaverPolicy {
    /** Private photos need a profile that is unlocked right now. Everything else falls back to artwork. */
    fun choice(unlocked: Profile?): ScreensaverChoice {
        val selected = unlocked?.screensaver ?: return ScreensaverChoice()
        return if (selected.source == ScreensaverSource.Immich && selected.albumId == null) ScreensaverChoice() else selected
    }
}
