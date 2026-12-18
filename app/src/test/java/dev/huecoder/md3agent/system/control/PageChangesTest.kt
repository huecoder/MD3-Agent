package dev.huecoder.md3agent.system.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageChangesTest {
    private fun page(url: String, title: String) = ScreenSnapshot(
        "org.cromite",
        listOf(
            testElement(1, url, role = "Input", viewId = "url_bar", editable = true),
            testElement(2, title, role = "WebView", clickable = false),
            testElement(3, "Submit"),
        ),
        0, 1080, 2400, emptyList(), ScreenProbe("org.cromite", 1L, emptyList()), emptyMap(),
    )

    @Test
    fun `the address bar and the page title are read from the screen`() {
        val screen = page("quiz.example/task/3", "Task 3")

        assertEquals("quiz.example/task/3", screen.address)
        assertEquals("Task 3", screen.pageTitle)
    }

    @Test
    fun `the same page and the first look report nothing`() {
        assertNull(PageChanges.note(page("quiz.example/task/3", "Task 3"), page("quiz.example/task/3/", "task 3")))
        assertNull(PageChanges.note(null, page("quiz.example", "Task 1")))
    }

    @Test
    fun `a moved address or title is reported with both values`() {
        val note = PageChanges.note(page("quiz.example/task/3", "Task 3"), page("quiz.example/task/1", "Task 1"))!!

        assertTrue(note.startsWith("The page changed: "))
        assertTrue(note.contains("address bar \"quiz.example/task/3\" → \"quiz.example/task/1\""))
        assertTrue(note.contains("page title \"Task 3\" → \"Task 1\""))
    }
}
