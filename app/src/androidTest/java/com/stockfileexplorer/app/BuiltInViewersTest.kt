package com.stockfileexplorer.app

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.stockfileexplorer.app.data.Archives
import org.junit.Assert.*
import org.junit.Test
import org.junit.After
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class BuiltInViewersTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val context = inst.targetContext
    private val device = UiDevice.getInstance(inst)
    private val root = File("/sdcard/Download/ViewerSamples")

    // This suite owns this fixture tree: remove it after every test so later suites
    // (e.g. the storage pyramid analysis) do not inherit a polluted file index.
    @After
    fun tearDownFixtures() {
        root.deleteRecursively()
    }
    private fun fixtures() {
        val fd = inst.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
        root.deleteRecursively()
        root.mkdirs()
        File(root,"rename-me.mp4").writeText("rename fixture")
        File(root,"occupied.txt").writeText("keep existing")
        inst.context.assets.list("viewers")!!.forEach { name ->
            inst.context.assets.open("viewers/$name").use { input -> File(root, name).outputStream().use { input.copyTo(it) } }
        }
    }
    // The player chrome is icon-only; state and actions live in content descriptions.
    private fun waitDesc(desc: String) {
        if (device.wait(Until.hasObject(By.desc(desc)), 15000)) return
        runCatching { screenshot("failure-desc-" + desc.filter { it.isLetterOrDigit() }) }
        throw AssertionError("Expected desc '$desc'")
    }
    private fun waitText(text: String) {
        if (device.wait(Until.hasObject(By.textContains(text)), 15000)) return
        // Evidence only: keep what was on screen when the expected text never appeared.
        runCatching {
            screenshot("failure-" + text.filter { it.isLetterOrDigit() })
            File("/sdcard/Download/sfe-viewers-failure-texts.txt").writeText(
                "expected=$text\nvisibleTexts=" + device.findObjects(By.pkg(device.currentPackageName ?: "")).mapNotNull { it.text }.take(60) + "\n" +
                "currentPackage=" + device.currentPackageName + "\n")
        }
        throw AssertionError("Expected '$text'")
    }
    // A recomposing list can invalidate a node between find and click: re-find and click again.
    private fun clickStable(text: String) {
        repeat(5) {
            try { val node = device.wait(Until.findObject(By.text(text)), 8000)
                if (node != null) { node.click(); return } }
            catch (_: androidx.test.uiautomator.StaleObjectException) { Thread.sleep(300) }
        }
        screenshot("click-failure-" + text.filter { it.isLetterOrDigit() })
        device.dumpWindowHierarchy(File("/sdcard/Download/sfe-viewers-click-failure.xml"))
        throw AssertionError("Could not click '$text'")
    }
    private fun screenshot(name: String) {
        val mode = InstrumentationRegistry.getArguments().getString("capture", "viewers")
        device.takeScreenshot(File("/sdcard/Download/sfe-$mode-$name.png"))
    }
    private fun mainAndDownload() {
        val fd = inst.uiAutomation.executeShellCommand("appops set ${context.packageName} MANAGE_EXTERNAL_STORAGE allow")
        android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes() }
        device.pressHome()
        // Let the Home transition finish first; otherwise it can land after the launch below and bury it.
        device.waitForIdle()
        Thread.sleep(800)
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        var shown = device.wait(Until.hasObject(By.text("Internal storage")), 15000)
        if (!shown) {
            // The launch can be swallowed while the previous test's activity is torn down: launch once more.
            context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            shown = device.wait(Until.hasObject(By.text("Internal storage")), 20000)
        }
        if (!shown) {
            screenshot("dashboard-missing")
            throw AssertionError("Dashboard absent: " + device.currentPackageName)
        }
        // The storage card opens the analysis now; the folder browser opens via its shortcut.
        clickStable("Main storage")
        waitText("Download");clickStable("Download")
        FileActionPreferences.saveBrowserSort(context, "NAME")
        // Other suites leave sibling folders in Download, so ViewerSamples can sit below the fold.
        run {
            val end = android.os.SystemClock.uptimeMillis() + 30000
            while (!device.hasObject(By.text("ViewerSamples")) && android.os.SystemClock.uptimeMillis() < end) {
                // Down-then-up scan: a long fling can carry the row past the screen, so come back too.
                repeat(6) { if (!device.hasObject(By.text("ViewerSamples"))) device.swipe(300, 900, 300, 300, 20) }
                repeat(8) { if (!device.hasObject(By.text("ViewerSamples"))) device.swipe(300, 300, 300, 900, 20) }
            }
        }
        waitText("ViewerSamples");clickStable("ViewerSamples")
    }
    private fun open(name: String) {
        // The index keeps refreshing while the test runs and can reset the list's scroll
        // position mid-swipe, so poll with a time budget instead of fixed swipe counts.
        // Poll with the proven down-then-up scan inside a time budget; the index refresh
        // can reset the list's scroll position mid-scan.
        val deadline = android.os.SystemClock.uptimeMillis() + 60000
        while (!device.hasObject(By.text(name)) && android.os.SystemClock.uptimeMillis() < deadline) {
            repeat(10) { if (!device.hasObject(By.text(name))) device.swipe(300, 900, 300, 300, 20) }
            repeat(12) { if (!device.hasObject(By.text(name))) device.swipe(300, 300, 300, 900, 20) }
        }
        waitText(name)
        // A click can land while the index refresh recomposes the list and get
        // swallowed (seen on the Library > Images route). Click and wait for the
        // viewer window; retry once on a fresh node when nothing opened.
        if (device.findObject(By.text(name))?.clickAndWait(Until.newWindow(), 10000) != true) {
            waitText(name)
            device.findObject(By.text(name))?.clickAndWait(Until.newWindow(), 10000)
        }
        assertTrue(device.wait(Until.hasObject(By.pkg(context.packageName)), 5000))
    }
    @Test fun openRenderPlayAndExtractThroughFolderUi() {
        fixtures();mainAndDownload()
        open("sample-picture.jpg");waitText("Rotate");assertTrue(device.wait(Until.hasObject(By.desc("Picture preview")),15000))
        screenshot("picture")
        device.findObject(By.desc("Picture preview")).pinchOpen(0.5f)
        screenshot("picture-zoomed")
        waitText("Rotate");device.findObject(By.text("Rotate")).click();screenshot("picture-rotated")
        // One tap on the picture hides all chrome (and the system bars); another tap returns them.
        device.findObject(By.desc("Picture preview")).click()
        assertTrue("rotate row hidden after tap", device.wait(Until.gone(By.text("Rotate")), 5000))
        assertTrue("bottom bar hidden after tap", device.wait(Until.gone(By.text("Share")), 5000))
        assertTrue("top bar hidden after tap", device.wait(Until.gone(By.text("Back")), 5000))
        screenshot("picture-fullscreen")
        device.findObject(By.desc("Picture preview")).click()
        waitText("Rotate");waitText("Share");screenshot("picture-fullscreen-off")
        device.pressBack()
        open("sample-reader.pdf");waitText("1 / 2");assertTrue(device.wait(Until.hasObject(By.desc("PDF page 1")),15000));screenshot("pdf-page1")
        device.findObject(By.text("Next")).click();waitText("2 / 2");assertTrue(device.wait(Until.hasObject(By.desc("PDF page 2")),15000));screenshot("pdf-page2");device.findObject(By.desc("PDF page 2")).pinchOpen(0.5f);screenshot("pdf-page2-zoomed")
        device.pressBack()
        open("sample-video.mp4");waitDesc("Playing");Thread.sleep(800);screenshot("video-playing")
        waitDesc("Pause");device.findObject(By.desc("Pause")).click();waitDesc("Paused");screenshot("video-paused")
        // Seek through the visible Compose slider, not a player test hook.
        val seek = device.wait(Until.findObject(By.res("video_seek")), 10000)
            ?: throw AssertionError("video seek bar missing")
        val seekBounds = seek.visibleBounds
        device.click(seekBounds.left + seekBounds.width() * 3 / 4, seekBounds.centerY())
        waitDesc("Play");device.findObject(By.desc("Play")).click();waitDesc("Playing");screenshot("video-resumed")
        // Two fingers pinch-zoom the video; the surface reports the scale for the test.
        device.findObject(By.res("video_remote_surface")).pinchOpen(0.5f)
        val scaleTag = device.wait(Until.findObject(By.res("video_scale")), 5000)
            ?: throw AssertionError("video scale readout missing")
        assertNotEquals("pinch zooms the video in", "1.00", scaleTag.text)
        screenshot("video-zoomed")
        device.pressBack()
        mainAndDownload()
        for (name in listOf("sample-bundle.zip", "sample-rar4.rar", "sample-rar5.rar")) {
            open(name);assertTrue(device.wait(Until.hasObject(By.text(java.util.regex.Pattern.compile("[0-9]+ entries"))),15000));screenshot(name.substringBeforeLast('.') + "-contents")
            device.findObject(By.text("Extract here")).click();waitText("Extracted to")
            screenshot(name.substringBeforeLast('.') + "-extracted")
            val output = root.listFiles()!!.filter { it.isDirectory && it.name.startsWith(name.substringBeforeLast('.')+"_extracted") }.maxBy { it.lastModified() }
            if (name.endsWith(".zip")) assertEquals("ZIP extraction works.\n", File(output,"notes/hello.txt").readText())
            else {
                assertEquals("file1\r\n", File(output,"FILE1.TXT").readText())
                assertEquals("file2\r\n", File(output,"FILE2.TXT").readText())
            }
            device.pressBack()
        }
    }
    @Test fun libraryAndRecentOpenInternallyAndErrorsStayInApp() {
        fixtures()
        // Recent and Library read the file index, and the fixtures are plain File
        // writes MediaStore never sees: only the full filesystem walk picks them up.
        com.stockfileexplorer.app.data.FileIndex.invalidate(full = true)
        mainAndDownload()
        open("broken-picture.jpg");waitText("Cannot open this file");screenshot("broken-picture-error");device.pressBack()
        open("broken-video.mp4");waitText("Cannot open this file");screenshot("broken-video-error");device.pressBack()
        open("sample-picture.png");waitText("Rotate");assertTrue(device.wait(Until.hasObject(By.desc("Picture preview")),15000));screenshot("png-picture");device.pressBack()
        open("broken.pdf");waitText("Cannot open this file");screenshot("broken-pdf-error");device.pressBack()
        open("unsafe.zip");waitText("Cannot open this file");screenshot("unsafe-zip-error");device.pressBack()
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        // Recent files moved from Library to Local home.
        device.wait(Until.findObject(By.res("home_recent_tile")), 15000)?.click()
            ?: throw AssertionError("Missing Local recent-files tile")
        open("sample-picture.jpg");waitText("Rotate");screenshot("recent-picture-route");device.pressBack()
        // startActivity is asynchronous: the previous Recent screen also has a Library
        // bottom tab. Wait for the NEW Local screen before clicking it, otherwise the
        // tap can hit the old Activity immediately before CLEAR_TASK replaces it.
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.wait(Until.findObject(By.res("home_recent_tile")), 15000)
            ?: throw AssertionError("New Local screen missing before Library route")
        clickStable("Library")
        clickStable("Images")
        open("sample-picture.jpg");waitText("Rotate");screenshot("library-picture-route");device.pressBack()
    }
    @Test fun cropAndRenameFromViewerMenu() {
        fixtures();mainAndDownload()
        open("sample-picture.jpg");waitText("Rotate");assertTrue(device.wait(Until.hasObject(By.desc("Picture preview")),15000))

        // Crop from the viewer's own Mehr menu; the default frame saves without dragging.
        device.findObject(By.text("More")).click();waitText("Crop")
        device.findObject(By.text("Crop")).click()
        waitText("Save");waitText("Cancel")
        assertTrue("zoom hint still shown", device.findObjects(By.textContains("Pinch to zoom")).isEmpty())
        screenshot("picture-crop-frame")
        device.findObject(By.text("Save")).click()
        waitText("Rotate")
        val cropped = File(root,"sample-picture-zugeschnitten.jpg")
        assertTrue("crop did not write a new file", cropped.exists())
        assertTrue("cropped file is empty", cropped.length() > 0)
        assertTrue("original was modified", File(root,"sample-picture.jpg").exists())
        screenshot("picture-crop-saved")

        // Rename from the same Mehr menu.
        device.findObject(By.text("More")).click();waitText("Rename")
        device.findObject(By.text("Rename")).click()
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000)
        assertNotNull(input)
        assertEquals("sample-picture.jpg", input.text)
        input.text = "renamed-picture.jpg"
        val button = device.wait(Until.findObject(By.res("dialog_confirm")), 5000)
        assertNotNull("rename dialog confirm button", button)
        device.click(button.visibleBounds.centerX(), button.visibleBounds.centerY())
        waitText("renamed-picture.jpg")
        assertFalse("old name still present", File(root,"sample-picture.jpg").exists())
        assertTrue(File(root,"renamed-picture.jpg").exists())
        screenshot("picture-renamed")
    }
    @Test fun wholeFilenameIncludingExtensionRename() {
        fixtures();mainAndDownload()
        openInList("rename-me.mp4").longClick()
        // Long-press selects the file directly (CX behavior); single-file rename lives
        // in the floating quick-actions card on the right. Match it by resource tags (the
        // language-proof form SelectionBarTest already proves) rather than English text.
        val bar = device.wait(Until.findObject(By.res("selection_bar")), 8000)
        if (bar == null) {
            runCatching {
                File("/sdcard/Download/sfe-viewers-failure-selectionbar.txt").writeText(
                    "visibleTexts=" + device.findObjects(By.pkg(device.currentPackageName ?: "")).mapNotNull { it.text }.take(60) + "\n")
            }
        }
        assertNotNull("Selection bar after long press", bar)
        assertNotNull(
            "Quick actions popup after long press",
            device.wait(Until.findObject(By.res("selection_quick_popup")), 5000)
        )
        val renameAction = device.wait(Until.findObject(By.res("quick_rename")), 5000)
        assertNotNull("Rename action in quick actions popup", renameAction)
        renameAction.click()
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 5000)
        assertEquals("rename-me.mp4", input.text)
        screenshot("rename-whole-name")
        // The small C button under the field copies the current filename without its extension.
        val copyBtn = device.wait(Until.findObject(By.res("dialog_copy_name")), 5000)
        assertNotNull("C copy button in rename dialog", copyBtn)
        copyBtn.click()
        val clipboard = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        var copied: String? = null
        val copyDeadline = android.os.SystemClock.uptimeMillis() + 5000
        while (android.os.SystemClock.uptimeMillis() < copyDeadline && copied != "rename-me") {
            copied = clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString()
            if (copied != "rename-me") Thread.sleep(100)
        }
        assertEquals("C button copies the filename without extension", "rename-me", copied)
        input.text = "renamed.txt"
        val button = device.wait(Until.findObject(By.res("dialog_confirm")), 5000)
        assertNotNull("rename dialog confirm button", button)
        val bounds = button.visibleBounds
        device.click(bounds.centerX(), bounds.centerY())
        openInList("renamed.txt")
        waitText("renamed.txt")
        assertFalse(File(root,"rename-me.mp4").exists())
        assertEquals("rename fixture", File(root,"renamed.txt").readText())
        screenshot("renamed-extension-result")
        assertFalse(com.stockfileexplorer.app.data.Rename.move(File(root,"renamed.txt"),"occupied.txt"))
        assertEquals("keep existing",File(root,"occupied.txt").readText())
        assertFalse(com.stockfileexplorer.app.data.Rename.move(File(root,"renamed.txt"),"../escape.txt"))
    }
    private fun openInList(name: String): androidx.test.uiautomator.UiObject2 {
        val deadline = android.os.SystemClock.uptimeMillis() + 60000
        while (!device.hasObject(By.text(name)) && android.os.SystemClock.uptimeMillis() < deadline) {
            repeat(12) { if (!device.hasObject(By.text(name))) device.swipe(300,900,300,300,20) }
            repeat(12) { if (!device.hasObject(By.text(name))) device.swipe(300,300,300,900,20) }
        }
        return device.wait(Until.findObject(By.text(name)),5000) ?: throw AssertionError("Missing $name")
    }
    @Test fun archiveSafetyAndRepeatExtraction() {
        fixtures()
        val zip = File(root,"sample-bundle.zip")
        val first = Archives.extract(zip)
        File(first,"notes/hello.txt").writeText("KEEP")
        val second = Archives.extract(zip)
        assertNotEquals(first.canonicalPath, second.canonicalPath)
        assertEquals("KEEP", File(first,"notes/hello.txt").readText())
        assertEquals("ZIP extraction works.\n", File(second,"notes/hello.txt").readText())
        try { Archives.extract(File(root,"unsafe.zip"));fail("Unsafe path was accepted") } catch (_: Exception) {}
        assertFalse(File(root,"escaped.txt").exists())
        try { Archives.extract(File(root,"duplicate.zip"));fail("Duplicate path was accepted") } catch (_: Exception) {}
        assertFalse(File(root,"duplicate_extracted").exists())
        try { Archives.extract(File(root,"corrupt.zip"));fail("Corrupt ZIP was accepted") } catch (_: IllegalArgumentException) {}
        assertFalse(File(root,"corrupt_extracted").exists())
        var calls = 0
        try { Archives.extract(zip, { if (++calls > 2) throw java.util.concurrent.CancellationException() });fail("Cancellation ignored") }
        catch (_: java.util.concurrent.CancellationException) {}
        for (name in listOf("compressed-solid-rar4.rar", "compressed-solid-rar5.rar")) {
            val out = Archives.extract(File(root,name))
            assertEquals(9, out.listFiles()!!.size)
            for (i in 1..9) assertEquals("file$i\n", File(out,"file$i.txt").readText())
        }
        try { Archives.extract(File(root,"encrypted-rar5.rar"));fail("Encrypted RAR was accepted") } catch (_: Exception) {}
        for (path in listOf("/absolute", "C:/escape", "a/../../escape", "..\\escape")) {
            try { Archives.safeTarget(root,path);fail("Unsafe path $path accepted") } catch (_: IllegalArgumentException) {}
        }
    }
}
