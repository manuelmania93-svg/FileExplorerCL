package com.stockfileexplorer.app

import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.os.Environment
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.stockfileexplorer.app.data.FileIndex
import com.stockfileexplorer.app.data.Trash
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class RecentFilesToolsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val german get() = context.resources.configuration.locales[0].language == "de"
    private val download = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    private val folder = File(download, "SfeRecentTools")
    private val first = "sfe-recent-01.jpg"
    private val clip = "sfe-recent-02.mp4"
    private val middle = "sfe-recent-03.jpg"
    private val doc = "sfe-recent-04.txt"
    private val last = "sfe-recent-05.jpg"
    private val other = "sfe-recent-06.bin"
    private fun enDe(en: String, de: String) = if (german) de else en
    private fun tag(value: String): UiObject2 = device.wait(Until.findObject(By.res(value)), 15000)
        ?: error("Missing UI resource: $value")
    private fun text(value: String): UiObject2 = device.wait(Until.findObject(By.text(value)), 15000)
        ?: error("Missing UI text: $value")
    private fun settledBounds(refind: () -> UiObject2): Rect {
        // Compose may replace accessibility nodes while initial indexing updates the shell.
        // Refetch the node instead of relaxing a layout assertion or replaying a click.
        repeat(6) {
            try { return refind().visibleBounds } catch (_: StaleObjectException) { SystemClock.sleep(150) }
        }
        error("The accessibility node kept changing during the bounds check")
    }
    private fun row(name: String) = tag("file_row_$name")
    private fun filter(type: String) { tag("recent_menu").click(); tag("recent_filter_$type").click() }
    private fun selected(count: Int) = text(enDe("$count selected", "$count ausgewählt"))
    private fun screenshot(name: String) {
        assertTrue(device.takeScreenshot(File(download, "sfe-recent-${enDe("en", "de")}-$name.png")))
    }

    @Test fun filtersAndRangeDriveTheActualTrashConfirmation() {
        InstrumentationRegistry.getArguments().getString("expectedLocale")?.let { expected ->
            assertEquals(expected, context.resources.configuration.locales[0].language)
        }
        assertTrue(Environment.isExternalStorageManager())
        folder.deleteRecursively()
        assertTrue(folder.mkdirs())
        val filenames = listOf(first, clip, middle, doc, last, other)
        try {
            val newest = System.currentTimeMillis() + 86_400_000L
            filenames.forEachIndexed { i, name ->
                File(folder, name).apply {
                    writeText("recents fixture $name")
                    assertTrue(setLastModified(newest - 2000L * i))
                }
            }
            FileActionPreferences.saveCategorySort(context, "search", "DATE", false)
            FileIndex.invalidate(full = true)
            context.startActivity(Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            tag("home_recent_tile").click()
            row(first)
            val header = settledBounds { text(enDe("Recent files", "Neue Dateien")) }
            tag("recent_menu").click()
            text(enDe("Select range (A–B)", "Bereich auswählen (A–B)"))
            text(enDe("File type", "Dateityp"))
            val overlay = settledBounds { tag("recent_overlay") }
            assertTrue("Overlay should be below the title", overlay.top >= header.bottom)
            assertTrue("Panel should cover only the top of the file list", overlay.bottom < device.displayHeight * 0.75)
            screenshot("menu")
            tag("recent_overlay_close").click()
            assertTrue(device.wait(Until.gone(By.res("recent_overlay")), 5000))
            row(first)
            tag("recent_menu").click()
            val reopened = settledBounds { tag("recent_overlay") }
            device.click(reopened.centerX(), reopened.bottom + 30)
            assertTrue("Outside tap dismisses the overlay", device.wait(Until.gone(By.res("recent_overlay")), 5000))
            row(first)
            tag("recent_menu").click(); tag("recent_sort_expand").click(); tag("recent_sort_NAME").click()
            tag("recent_menu").click(); tag("recent_sort_expand").click(); tag("recent_sort_DATE").click()
            filter("VIDEOS")
            assertEquals("Videos", tag("recent_active_filter").text)
            row(clip)
            assertFalse(device.hasObject(By.res("file_row_$first")))
            filter("DOCUMENTS")
            row(doc)
            assertFalse(device.hasObject(By.res("file_row_$clip")))
            filter("OTHER")
            row(other)
            filter("ALL")
            row(clip)
            row(first)

            // The first endpoint doesn't select anything destructively; Back cancels the mode.
            tag("recent_menu").click(); tag("recent_range_menu").click()
            tag("recent_range_hint")
            row(first).click()
            text(enDe("Tap the last file (B).", "Tippe auf die letzte Datei (B)."))
            device.pressBack()
            tag("recent_menu")
            assertNull(device.findObject(By.res("selection_bar")))
            filenames.forEach { assertTrue(File(folder, it).exists()) }

            // The document and clip sit BETWEEN these images by modification date.
            // After enabling the image filter they must stay outside a reverse range.
            filter("IMAGES")
            assertEquals(enDe("Images", "Bilder"), tag("recent_active_filter").text)
            row(middle)
            assertFalse(device.hasObject(By.res("file_row_$clip")))
            tag("recent_menu").click(); tag("recent_range_menu").click()
            row(last).click()
            text(enDe("Tap the last file (B).", "Tippe auf die letzte Datei (B)."))
            // The first pick has to confirm itself on the row, otherwise A–B looks dead.
            assertNotNull("The first pick must show as selected",
                device.wait(Until.findObject(By.res("row_check_$last").checked(true)), 5000))
            screenshot("range-pick-last")
            row(first).click()
            selected(3)
            screenshot("range-selected")
            tag("selection_delete").click()
            text(enDe("Move 3 item(s) to Papierkorb?", "3 Element(e) in den Papierkorb verschieben?"))
            screenshot("trash-confirm")
            filenames.forEach { assertTrue("No deletion before confirm: $it", File(folder, it).exists()) }
            tag("dialog_confirm").click()
            assertTrue(device.wait(Until.gone(By.res("file_row_$first")), 15000))
            for (name in listOf(first, middle, last)) {
                assertFalse("Selected file should move to trash: $name", File(folder, name).exists())
                assertTrue("Trash entry missing: $name", Trash.list().any { it.originalPath == File(folder, name).absolutePath })
            }
            for (name in listOf(clip, doc, other)) assertTrue("Filtered-out file must remain: $name", File(folder, name).exists())

            // The toolbar shortcut uses a previously selected file as A; ordinary multi-select stays manual.
            filter("ALL")
            text(clip).longClick()
            selected(1)
            tag("recent_range_selection").click()
            text(enDe("Tap the last file (B).", "Tippe auf die letzte Datei (B)."))
            row(other).click()
            selected(3)
            device.pressBack()
            tag("recent_menu")
        } catch (error: Throwable) {
            runCatching { screenshot("failure") }
            runCatching { device.dumpWindowHierarchy(File(download, "sfe-recent-${enDe("en", "de")}-failure.xml")) }
            throw error
        } finally {
            folder.deleteRecursively()
            FileIndex.invalidate(full = true)
        }
    }
}
