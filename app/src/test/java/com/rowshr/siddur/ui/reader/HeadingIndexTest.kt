package com.rowshr.siddur.ui.reader

import com.rowshr.siddur.model.PrayerBlock
import com.rowshr.siddur.model.PrayerLeafText
import com.rowshr.siddur.model.PrayerParagraph
import com.rowshr.siddur.model.SiddurNode
import org.junit.Assert.assertEquals
import org.junit.Test

class HeadingIndexTest {
    private fun node(id: String) = SiddurNode(id, "Title $id", "כותרת", "Ref $id", "Ref $id")

    private fun loaded(id: String, paragraphs: Int) = PrayerBlock(
        node(id),
        PrayerBlock.State.Loaded(PrayerLeafText("Ref $id", "Ref $id", "Title $id", "כותרת", paragraphs = List(paragraphs) { PrayerParagraph(it, "א", "a") })),
    )

    @Test
    fun countsHeadingAndParagraphRows() {
        val blocks = listOf(loaded("a", 3), loaded("b", 2), loaded("c", 1))
        assertEquals(0, headingIndex(blocks, "a"))
        assertEquals(4, headingIndex(blocks, "b"))
        assertEquals(7, headingIndex(blocks, "c"))
    }

    @Test
    fun emptyPrayerStillTakesOneRowForItsPlaceholder() {
        val blocks = listOf(loaded("a", 0), loaded("b", 2))
        assertEquals(2, headingIndex(blocks, "b"))
    }

    @Test
    fun loadingAndFailedBlocksTakeOneRow() {
        val blocks = listOf(
            PrayerBlock(node("a"), PrayerBlock.State.Loading),
            PrayerBlock(node("b"), PrayerBlock.State.Failed("offline")),
            loaded("c", 1),
        )
        assertEquals(2, headingIndex(blocks, "b"))
        assertEquals(4, headingIndex(blocks, "c"))
    }

    @Test
    fun leadingNoticeShiftsEveryHeading() {
        val blocks = listOf(loaded("a", 2), loaded("b", 1))
        assertEquals(1, headingIndex(blocks, "a", leadingItems = 1))
        assertEquals(4, headingIndex(blocks, "b", leadingItems = 1))
    }
}
