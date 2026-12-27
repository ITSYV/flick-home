package app.flick.tv.screensaver

import kotlin.random.Random

/**
 * Random order without early repeats. What was shown stays at the back until every photo had its turn, also when the
 * screensaver stops and starts again. Kept in memory only.
 */
internal class PhotoDeck(private val random: Random = Random.Default) {
    private var source: String? = null
    private val shown = mutableSetOf<String>()

    @Synchronized fun order(name: String, photos: List<ScreensaverPhoto>): List<ScreensaverPhoto> {
        if (name != source) { source = name; shown.clear() }
        val (seen, fresh) = photos.partition { it.url in shown }
        if (fresh.isNotEmpty()) return fresh.shuffled(random)
        shown.clear()
        // The last photo of a round should not open the next one.
        return seen.shuffled(random).let { if (it.size > 1 && it.first().url == last) it.drop(1) + it.first() else it }
    }

    @Synchronized fun shown(photo: ScreensaverPhoto) { shown += photo.url; last = photo.url }
    private var last: String? = null
}
