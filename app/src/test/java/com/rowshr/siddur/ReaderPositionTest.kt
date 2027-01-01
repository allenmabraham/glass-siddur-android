package com.rowshr.siddur

import androidx.compose.runtime.saveable.SaverScope
import com.rowshr.siddur.ui.reader.ReaderPosition
import com.rowshr.siddur.ui.reader.ReaderRows
import com.rowshr.siddur.ui.reader.ReadingAnchor
import com.rowshr.siddur.ui.reader.headingKey
import com.rowshr.siddur.ui.reader.loadingKey
import com.rowshr.siddur.ui.reader.paragraphKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReaderPositionTest {
    @Test
    fun `contents jump follows the heading as notice and earlier prayer rows change`() {
        val later = headingKey("later")
        val jump = ReadingAnchor(later)
        val loading = ReaderRows(listOf(headingKey("earlier"), loadingKey("earlier"), later))
        val loaded = ReaderRows(listOf("notice", headingKey("earlier"), paragraphKey("earlier", 0), paragraphKey("earlier", 1), later))
        val empty = ReaderRows(listOf("notice", headingKey("earlier"), "e:earlier", later))

        assertEquals(ReaderRows.Target(later, 2, 0f), loading.target(jump))
        assertEquals(ReaderRows.Target(later, 4, 0f), loaded.target(jump))
        assertEquals(ReaderRows.Target(later, 3, 0f), empty.target(jump))
        assertNull(loaded.target(ReadingAnchor(headingKey("missing"))))
    }

    @Test
    fun `recreated reader waits for the saved paragraph even after other blocks load`() {
        val paragraph = paragraphKey("later", 3)
        val saved = ReadingAnchor(paragraph, 0.4f)
        val partial = ReaderRows(listOf(headingKey("earlier"), paragraphKey("earlier", 0), headingKey("later"), loadingKey("later")))
        val ready = ReaderRows(listOf(headingKey("earlier"), paragraphKey("earlier", 0), headingKey("later"), paragraph))
        assertNull(partial.target(saved))
        assertEquals(ReaderRows.Target(paragraph, 3, 0.4f), ready.target(saved))
        assertEquals(40, saved.offset(100))
        assertEquals(120, saved.offset(300))
    }

    @Test
    fun `missing paragraph resolves to its own heading not the start of the service`() {
        val saved = ReadingAnchor(paragraphKey("later", 7), 0.8f)
        val rows = ReaderRows(listOf(headingKey("earlier"), "e:earlier", headingKey("later"), "f:later"))
        assertEquals(ReaderRows.Target(headingKey("later"), 2, 0f), rows.target(saved))
        assertNull(ReaderRows(listOf(headingKey("earlier"))).target(saved))
    }

    @Test
    fun `saved state round trips semantic row fraction and pending jump`() {
        val saved = listOf(paragraphKey("later", 7), 0.8f, headingKey("destination"))
        val restored = requireNotNull(ReaderPosition.Saver.restore(saved))
        val scope = SaverScope { true }
        val roundTrip = with(ReaderPosition.Saver) { scope.save(restored) }
        assertEquals(saved, roundTrip)
    }
}
