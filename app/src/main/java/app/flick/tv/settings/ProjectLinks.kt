package app.flick.tv.settings

import app.flick.tv.BuildConfig

object ProjectLinks {
    const val ORIGINAL = "https://github.com/alphasixtyfive/flick-tv"
    /** GitHub Actions records the repository that built this APK, so a fork updates from itself. */
    const val REPOSITORY_ID = BuildConfig.UPDATE_REPOSITORY_ID
    val releaseRepositories = setOfNotNull(BuildConfig.UPDATE_REPOSITORY.ifEmpty { null })
    val SOURCE = releaseRepositories.firstOrNull()?.let { "https://github.com/$it" } ?: ORIGINAL
    const val LICENCES = "$ORIGINAL/blob/main/THIRD_PARTY_NOTICES.md"
    const val DEVELOPER = "https://github.com/alphasixtyfive"
    const val SETUP = "$ORIGINAL#home-assistant"
    fun allowed(url: String) = url in setOf(SOURCE, LICENCES, DEVELOPER, SETUP)
}
