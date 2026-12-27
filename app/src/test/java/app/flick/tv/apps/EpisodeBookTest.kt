package app.flick.tv.apps

import org.junit.Assert.*
import org.junit.Test

class EpisodeBookTest {
    private val vrt = EpisodeBook.VRT
    private val vtm = EpisodeBook.VTM
    private fun at(text: String, left: Float = .6f, top: Float = .2f) = ScreenText(text, left, top)
    private fun book(app: String, vararg screen: ScreenText) = EpisodeBook().apply { read(app, screen.toList(), 0) }

    @Test fun vrtListGivesSeasonAndNumber() {
        val book = book(vrt, at("Seizoen 1 (5 van 5 afl.)"), at("Seizoen 1, Aflevering 1, Kiekenbil, Eén wensbotje, vier vrienden, 30 minuten, 1 van 5"),
            at("Seizoen 1, Aflevering 4, Boompje, Cava, picknick, boompje. Wat kan er misgaan?, 24 minuten, 4 van 5"))
        assertEquals(EpisodeNumber(1, 1), book.find(vrt, "Altijd welkom", "Kiekenbil", 1))
        assertEquals(EpisodeNumber(1, 4), book.find(vrt, "Altijd welkom", "Boompje", 1))
        assertNull(book.find(vrt, "Altijd welkom", "Kieken", 1))
        assertNull(book.find(vtm, "Altijd welkom", "Kiekenbil", 1))
    }

    @Test fun vtmPlayerGivesSeasonAndNumber() {
        assertEquals(EpisodeNumber(1, 1), book(vtm, at("Sergio"), at("S1 A1 Peter Van den Begin")).find(vtm, "Sergio", "Peter Van den Begin", 1))
        assertEquals(EpisodeNumber(12, 105), book(vtm, at("S12 A105 De ruzie")).find(vtm, "Soap", "De ruzie", 1))
    }

    @Test fun vtmPageNeedsTheHeadingAboveTheEpisode() {
        val menu = listOf(at("Seizoen 1", .07f, .26f), at("Seizoen 2", .07f, .36f))
        val book = EpisodeBook().apply { read(vtm, menu + at("9. Laatste", top = .1f) + at("Seizoen 2", .39f, .3f) + at("1. Begin afspelen", top = .4f) + at("1. Begin", top = .4f), 0) }
        assertEquals(EpisodeNumber(2, 1), book.find(vtm, "Show", "Begin", 1))
        assertNull(book.find(vtm, "Show", "Laatste", 1))
    }

    @Test fun twoPossibleAnswersGiveNone() {
        val book = book(vrt, at("Seizoen 1, Aflevering 1, Finale, x"), at("Seizoen 2, Aflevering 8, Finale, y"))
        assertNull(book.find(vrt, "Show", "Finale", 1))
    }

    @Test fun oldScreensAreForgottenButAFoundEpisodeStays() {
        val book = book(vrt, at("Seizoen 1, Aflevering 1, Een, x"), at("Seizoen 1, Aflevering 2, Twee, x"))
        assertNotNull(book.find(vrt, "Show", "Een", 1))
        val later = 4 * 3_600_000L
        assertEquals(EpisodeNumber(1, 1), book.find(vrt, "Show", "Een", later))
        assertNull(book.find(vrt, "Show", "Twee", later))
        assertNull(book.find(vrt, "Andere show", "Een", later))
    }

    @Test fun otherAppsAreNotRead() { assertNull(book("com.other", at("S1 A1 Een")).find("com.other", "Show", "Een", 1)) }
}
