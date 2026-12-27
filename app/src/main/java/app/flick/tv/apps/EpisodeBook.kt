package app.flick.tv.apps

import java.text.Normalizer
import java.util.Locale

/** Words on a screen, with the left and top edge as a share of the screen. */
internal data class ScreenText(val text: String, val left: Float, val top: Float)

internal data class EpisodeNumber(val season: Int, val number: Int)

/**
 * VTM GO and VRT MAX name an episode by its title only, but write season and number on their own screens. This
 * remembers what was on those screens, and answers for the title that plays. When two answers fit, there is none.
 */
internal class EpisodeBook {
    /** [words] starts with the episode title; VRT MAX puts its description right behind it. */
    private data class Line(val packageName: String, val words: String, val episode: EpisodeNumber, val seenAt: Long)
    private var lines = listOf<Line>()
    private val known = LinkedHashMap<String, EpisodeNumber>()

    @Synchronized fun read(packageName: String, screen: List<ScreenText>, now: Long) {
        val found = when (packageName) {
            VRT -> screen.mapNotNull { vrt.find(it.text)?.destructured }.map { (season, number, words) -> Triple(season, number, words) }
            VTM -> screen.mapNotNull { player.find(it.text)?.destructured }.map { (season, number, words) -> Triple(season, number, words) } + vtmPage(screen)
            else -> return
        }.mapNotNull { (season, number, words) ->
            val value = EpisodeNumber(season.toIntOrNull() ?: return@mapNotNull null, number.toIntOrNull() ?: return@mapNotNull null)
            words.trim().takeIf(String::isNotEmpty)?.let { Line(packageName, it, value, now) }
        }
        if (found.isEmpty()) return
        lines = (found + lines.filter { old -> now - old.seenAt < KEEP_MILLIS && found.none { it.packageName == old.packageName && it.words == old.words && it.episode == old.episode } }).take(300)
    }

    @Synchronized fun find(packageName: String, show: String, title: String, now: Long): EpisodeNumber? {
        val wanted = plain(title).ifEmpty { return null }
        val key = packageName + "\n" + plain(show) + "\n" + wanted
        known[key]?.let { return it }
        val fits = lines.filter { it.packageName == packageName && now - it.seenAt < KEEP_MILLIS && startsWith(it.words, wanted) }
        val answer = fits.map { it.episode }.distinct().singleOrNull() ?: return null
        if (known.size >= 200) known.remove(known.keys.first())
        known[key] = answer
        return answer
    }

    /** On its page VTM GO writes "3. Title" below the heading of a season. Without that heading nothing is certain. */
    private fun vtmPage(screen: List<ScreenText>): List<Triple<String, String, String>> {
        val list = screen.filter { it.left > .3f }
        val headings = list.mapNotNull { part -> season.find(part.text)?.let { it.groupValues[1] to part.top } }
        return list.mapNotNull { part ->
            val (number, words) = numbered.find(part.text)?.destructured ?: return@mapNotNull null
            if (words.endsWith(" afspelen")) return@mapNotNull null
            val above = headings.filter { it.second <= part.top }.maxByOrNull { it.second } ?: return@mapNotNull null
            Triple(above.first, number, words)
        }
    }

    private fun startsWith(words: String, wanted: String): Boolean {
        if (plain(words) == wanted) return true
        var comma = words.indexOf(", ")
        while (comma > 0) { if (plain(words.substring(0, comma)) == wanted) return true; comma = words.indexOf(", ", comma + 1) }
        return false
    }

    companion object {
        const val VRT = "be.vrt.vrtnu"
        const val VTM = "be.vmma.vtm.zenderapp"
        private const val KEEP_MILLIS = 3 * 3_600_000L
        private val vrt = Regex("(?i)^Seizoen (\\d{1,4}), Aflevering (\\d{1,4}), (.+)$")
        private val player = Regex("^S(\\d{1,4})\\s*[-·•]?\\s*A(\\d{1,4})(?!\\d)[\\s:·•-]*(.+)$")
        private val season = Regex("(?i)^Seizoen (\\d{1,4})$")
        private val numbered = Regex("^(\\d{1,4})\\. (.+)$")
        private fun plain(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    }
}
