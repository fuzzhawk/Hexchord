package io.github.fuzzhawk.hexchords

import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

/** Runs the packaged app on a device. The web app's own logic is covered by its fixtures; this covers the wrapper. */
@RunWith(AndroidJUnit4::class)
class AppTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private lateinit var app: ActivityScenario<MainActivity>

    @Before
    fun open() {
        app = ActivityScenario.launch(MainActivity::class.java)
        waitFor("document.querySelectorAll('#map .h').length", "37")
    }

    @After
    fun close() = app.close()

    @Test
    fun bundledFontLoads() = waitFor("[...document.fonts].some(f => f.status == 'loaded')", "true")

    @Test
    fun defaultSongExportsTheReferenceMidi() {
        val expected = referenceMidi().toHex()
        js("put(DEF())")
        assertEquals("\"$expected\"", js("[...midi('cbd')].map(x => x.toString(16).padStart(2, '0')).join('')"))
    }

    @Test
    fun playbackRunsAndStopsInTheBackground() {
        js("document.getElementById('play').click()")
        waitFor("AC.state == 'running' && posB > 1", "true")
        device.pressHome()
        waitFor("playing", "false")
        waitFor("AC.state", "\"suspended\"")
    }

    @Test
    fun draftSurvivesARestart() {
        js("setBpm(137)")
        waitFor("JSON.parse(localStorage.getItem(KEY)).bpm", "137")
        app.recreate()
        waitFor("typeof S == 'object' && S.bpm", "137")
    }

    @Test
    fun backClosesTheLibraryFirst() {
        js("document.getElementById('songs').click()")
        waitFor("document.getElementById('lib').open", "true")
        SystemClock.sleep(500)
        device.pressBack()
        waitFor("document.getElementById('lib').open", "false")
        waitFor("document.hidden", "false")
    }

    @Test
    fun midiSavesThroughTheFilePicker() {
        val name = "device-test-${System.currentTimeMillis()}.mid"
        js("put(DEF()); songs.set('t', { name: '${name.removeSuffix(".mid")}', song: DEF() }); S.songId = 't'")
        js("document.querySelector('[data-tab=\"3\"]').click(); document.getElementById('export').click()")
        // The picker shows Save before it is ready, and ignores taps until it is enabled.
        val ready = By.clickable(true).enabled(true).text(Pattern.compile("save", Pattern.CASE_INSENSITIVE))
        val save = device.wait(Until.findObject(ready), 20_000)
        assertNotNull("The file picker did not open", save)
        save.click()

        val expected = MessageDigest.getInstance("MD5").digest(referenceMidi()).toHex()
        val deadline = SystemClock.uptimeMillis() + 20_000
        var saved = ""
        while (!saved.startsWith(expected) && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(200)
            saved = device.executeShellCommand("find /sdcard/ -name $name -exec md5sum {} ;")
        }
        if (!saved.startsWith(expected)) fail("Expected a file with MD5 $expected but found \"$saved\"\n${onScreen()}")
        device.executeShellCommand("rm ${saved.substringAfter(' ').trim()}")
    }

    @Test
    fun midiOpensTheShareSheet() {
        js("document.querySelector('[data-tab=\"3\"]').click(); document.getElementById('shareparts').click()")
        val sheet = By.pkg(Pattern.compile("android|.*intentresolver"))
        assertNotNull("The share sheet did not open", device.wait(Until.findObject(sheet), 20_000))
        device.pressBack()
    }

    private fun js(code: String): String {
        val done = CountDownLatch(1)
        var result = ""
        app.onActivity { it.web.evaluateJavascript(code) { value -> result = value; done.countDown() } }
        check(done.await(10, TimeUnit.SECONDS)) { "No answer from: $code" }
        return result
    }

    private fun waitFor(code: String, expected: String) {
        val deadline = SystemClock.uptimeMillis() + 30_000
        var last = ""
        while (SystemClock.uptimeMillis() < deadline) {
            last = js(code)
            if (last == expected) return
            SystemClock.sleep(200)
        }
        fail("Expected $expected but got $last from: $code\n${onScreen()}")
    }

    private fun onScreen() = "On screen, in ${device.currentPackageName}: " +
        device.findObjects(By.text(Pattern.compile(".+"))).map { "${it.text}${if (it.isEnabled) "" else " (disabled)"}" }

    private fun referenceMidi() = instrumentation.context.assets.open("default-song.mid").use { it.readBytes() }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }
}
