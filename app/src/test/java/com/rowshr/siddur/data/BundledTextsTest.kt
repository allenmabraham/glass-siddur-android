package com.rowshr.siddur.data

import com.rowshr.siddur.model.Nusach
import com.rowshr.siddur.model.SiddurNode
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** Reads the real bundled assets; unit tests run with the module directory as the working directory. */
class BundledTextsTest {
    @get:Rule val temp = TemporaryFolder()

    private val assets = File("src/main/assets")
    private val bundled = BundledTexts { path -> File(assets, path).inputStream() }
    private val json = Json { ignoreUnknownKeys = true }

    private fun index(nusach: Nusach): SiddurNode =
        json.decodeFromString(SiddurNode.serializer(), File(assets, "indices/${nusach.resourceName}.json").readText())

    private fun offlineRepository() = TextRepository(temp.newFolder("cache"), bundled, fetch = { ref -> fail("Fetched $ref from Sefaria instead of the bundle"); error("unreachable") })

    @Test
    fun ariRefsMapToTheAriBundle() {
        assertEquals(Nusach.ARI, bundled.nusach("Weekday Siddur Chabad, Shacharit, Hodu"))
        assertEquals(47, bundled.count(Nusach.ARI))
    }

    @Test
    fun everyAriPrayerResolvesFromTheBundle() = runBlocking {
        val leaves = index(Nusach.ARI).leaves
        assertEquals(47, leaves.size)
        leaves.forEach { leaf -> assertNotNull("Not bundled: ${leaf.ref}", bundled.leaf(leaf.ref)) }
    }

    @Test
    fun ariPrayersLoadOfflineWithoutTheNetwork() = runBlocking {
        val repository = offlineRepository()
        val leaves = index(Nusach.ARI).leaves
        val refs = listOf("Weekday Siddur Chabad, Shacharit, Hodu", leaves.first().ref, leaves[leaves.size / 2].ref, leaves.last().ref)
        refs.forEach { ref ->
            val text = repository.text(ref)
            assertEquals(ref, text.ref)
            assertTrue("No paragraphs for $ref", text.paragraphs.isNotEmpty())
            assertTrue("No Hebrew for $ref", text.paragraphs.any { it.hasHebrew })
        }
    }

    @Test
    fun everyNusachTableOfContentsIsFullyBundled() = runBlocking {
        Nusach.entries.forEach { nusach ->
            index(nusach).leaves.forEach { leaf ->
                assertEquals("Wrong siddur for ${leaf.ref}", nusach, bundled.nusach(leaf.ref))
                assertNotNull("Not bundled: ${leaf.ref}", bundled.leaf(leaf.ref))
            }
        }
    }
}
