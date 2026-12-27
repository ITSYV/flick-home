package app.flick.tv.screensaver

enum class ScreensaverSource(val label: String) {
    Scenery("Built-in artwork"),
    Bing("Bing photo of the day"),
    Nasa("NASA space photos"),
    Immich("Immich album"),
}

data class ScreensaverChoice(val source: ScreensaverSource = ScreensaverSource.Scenery,
    val albumId: String? = null, val albumName: String? = null) {
    val label: String get() = if (source == ScreensaverSource.Immich) albumName ?: source.label else source.label

    companion object {
        private val album = Regex("[0-9a-fA-F-]{36}")
        fun validAlbum(value: String) = album.matches(value)
    }
}
