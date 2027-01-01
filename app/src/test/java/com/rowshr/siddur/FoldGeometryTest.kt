package com.rowshr.siddur

import androidx.compose.ui.unit.dp
import com.rowshr.siddur.fold.FoldBounds
import com.rowshr.siddur.fold.FoldPanes
import com.rowshr.siddur.fold.Pane
import com.rowshr.siddur.fold.ReadingArrangement
import com.rowshr.siddur.fold.SpreadPages
import com.rowshr.siddur.fold.resolveFold
import com.rowshr.siddur.settings.LanguageMode
import com.rowshr.siddur.ui.reader.readerPanes
import org.junit.Assert.assertEquals
import org.junit.Test

class FoldGeometryTest {
    @Test
    fun `horizontal flat hard hinge stays out of both panes`() {
        val hinge = FoldBounds(0f, 260f, 800f, 294f, vertical = false,
            halfOpened = false, separates = false, occludes = true)

        assertEquals(
            FoldPanes.Stacked(Pane(0f, 0f, 800f, 260f), Pane(0f, 294f, 800f, 206f)),
            resolveFold(800f, 500f, hinge),
        )
        assertEquals(FoldPanes.Page, resolveFold(800f, 500f, hinge.copy(occludes = false)))
    }

    @Test
    fun `horizontal half opened crease works with a zero height gutter`() {
        val fold = FoldBounds(0f, 260f, 800f, 260f, vertical = false,
            halfOpened = true, separates = true, occludes = false)
        assertEquals(
            FoldPanes.Stacked(Pane(0f, 0f, 800f, 260f), Pane(0f, 260f, 800f, 240f)),
            resolveFold(800f, 500f, fold),
        )
    }

    @Test
    fun `narrow landscape slot picks a safe pane rather than crossing the gap`() {
        val hinge = FoldBounds(0f, 70f, 800f, 105f, vertical = false,
            halfOpened = false, separates = true, occludes = true)

        assertEquals(FoldPanes.Single(Pane(0f, 105f, 800f, 205f)), resolveFold(800f, 310f, hinge))
        assertEquals(FoldPanes.Single(Pane(0f, 0f, 800f, 70f)), resolveFold(800f, 130f, hinge))
    }

    @Test
    fun `off-center book accounts for the rail and keeps physical sides`() {
        // The hinge starts 400dp into the window, or 320dp after the 80dp rail.
        val hinge = FoldBounds(320f, 0f, 352f, 660f, vertical = true,
            halfOpened = false, separates = true, occludes = true)
        assertEquals(
            FoldPanes.Book(Pane(0f, 0f, 320f, 660f), Pane(352f, 0f, 388f, 660f)),
            resolveFold(740f, 660f, hinge),
        )
        assertEquals(FoldPanes.Single(Pane(0f, 0f, 320f, 660f)), resolveFold(410f, 660f, hinge))
    }

    @Test
    fun `clipped or unspanned windows don't promote an invisible hinge to two panes`() {
        val hinge = FoldBounds(-16f, 0f, 10f, 660f, vertical = true,
            halfOpened = false, separates = true, occludes = true)

        assertEquals(FoldPanes.Single(Pane(10f, 0f, 340f, 660f)), resolveFold(350f, 660f, hinge))
        assertEquals(FoldPanes.Page, resolveFold(350f, 660f, hinge.copy(right = 0f)))
        assertEquals(FoldPanes.Page, resolveFold(900f, 660f, null))
    }

    @Test
    fun `continuous flat vertical fold can still use a book without being a hard obstruction`() {
        val crease = FoldBounds(300f, 0f, 300f, 680f, vertical = true,
            halfOpened = false, separates = false, occludes = false)

        assertEquals(
            FoldPanes.Book(Pane(0f, 0f, 300f, 680f), Pane(300f, 0f, 420f, 680f)),
            resolveFold(720f, 680f, crease),
        )
        assertEquals(FoldPanes.Page, resolveFold(410f, 680f, crease))
    }

    @Test
    fun `book and tabletop reader chrome use an unobstructed physical pane`() {
        val book = ReadingArrangement.Spread(SpreadPages(left = 280.dp, gutter = 72.dp, right = 348.dp))
        val bilingual = readerPanes(book, 740f, 660f, 20.dp, LanguageMode.BILINGUAL)
        assertEquals(Pane(0f, 0f, 740f, 660f), bilingual.text)
        assertEquals(Pane(352f, 0f, 388f, 660f), bilingual.title)
        assertEquals(bilingual.title, bilingual.toolbar)
        val english = readerPanes(book, 740f, 660f, 20.dp, LanguageMode.ENGLISH)
        assertEquals(Pane(0f, 0f, 320f, 660f), english.toolbar)
        assertEquals(bilingual.title, english.facing)

        val tabletop = readerPanes(ReadingArrangement.Tabletop(260.dp, 34.dp), 800f, 500f, 20.dp, LanguageMode.HEBREW)
        assertEquals(Pane(0f, 0f, 800f, 260f), tabletop.text)
        assertEquals(Pane(0f, 294f, 800f, 206f), tabletop.toolbar)
        assertEquals(tabletop.toolbar, tabletop.facing)
    }
}
