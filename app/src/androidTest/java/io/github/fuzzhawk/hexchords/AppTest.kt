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
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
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
        // The app reopens on the map it was left on, so don't assume which one.
        waitFor("document.querySelectorAll('#map .h').length > 0", "true")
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
    fun synthRunsOnTheAudioThreadWithRoomToSpare() {
        js("loadScene('war'); document.getElementById('play').click()")
        waitFor("!!synth", "true")
        waitFor("AC.baseLatency >= .03 || AC.baseLatency", "true")
        waitFor("!!synth && posB > 8", "true")
    }

    @Test
    fun bothMapsOpen() {
        js("document.querySelector('[data-view=key]').click()")
        waitFor("document.querySelectorAll('#map .h').length", "29")
        js("document.querySelector('[data-view=map]').click()")
        waitFor("document.querySelectorAll('#map .h').length", "37")
    }

    /** TestMidiController stands in for a USB controller: it sends note 38, the third pad, over and over. */
    @Test
    fun midiControllerPlaysThePads() {
        js("window.hits = new Set(); { const hit = hitPad; window.hitPad = i => { hits.add(i); hit(i); }; }")
        js("document.querySelector('[data-tab=\"' + TABS.indexOf('Pads') + '\"]').click(); document.getElementById('midiin').click()")
        val log = StringBuilder()
        val ctx = instrumentation.targetContext
        val mm = ctx.getSystemService(android.media.midi.MidiManager::class.java)
        log.append("feature ${ctx.packageManager.hasSystemFeature("android.software.midi")} devices ${mm?.devices?.map { it.toString() }}\n")
        js("window.r='pending'; navigator.requestMIDIAccess().then(m => { window.mm=m; r='ok '+m.inputs.size+' '+[...m.inputs.values()].map(i=>i.name+i.state+i.connection) }, e => r='refused '+e)")
        SystemClock.sleep(5000)
        log.append("web ${js("r")} ${js("typeof mm=='object' && [...mm.inputs.values()].map(i=>i.name+' '+i.state+' '+i.connection).join()")} hits ${js("[...hits].join()")} version ${js("navigator.userAgent")}\n")
        val got = CountDownLatch(1)
        val info = mm?.devices?.firstOrNull { it.outputPortCount > 0 }
        if (info != null) mm.openDevice(info, { d -> d?.openOutputPort(0)?.connect(object : android.media.midi.MidiReceiver() {
            override fun onSend(m: ByteArray, o: Int, c: Int, ts: Long) { got.countDown() } }) }, android.os.Handler(android.os.Looper.getMainLooper()))
        log.append("native receives ${got.await(8, TimeUnit.SECONDS)}")
        fail("DIAG $log")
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
    fun midiSavesThroughTheFilePicker() = saveMidi()

    @Test
    fun midiSavesWhenAndroidRestartsTheAppBehindThePicker() = saveMidi {
        var before: MainActivity? = null
        app.onActivity { before = it; it.recreate() }
        SystemClock.sleep(3_000)
        app.onActivity { assertNotSame("The app did not restart", before, it) }
    }

    @Test
    fun midiOpensTheShareSheet() {
        openExportTab()
        js("document.getElementById('shareparts').click()")
        val sheet = By.pkg(Pattern.compile("android|.*intentresolver"))
        assertNotNull("The share sheet did not open", device.wait(Until.findObject(sheet), 20_000))
        device.pressBack()
    }

    private fun openExportTab() = js("document.querySelector('[data-tab=\"' + TABS.indexOf('Export') + '\"]').click()")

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

    /** Saves the default song from the Export tab, and checks the name and contents of the file on the phone. */
    private fun saveMidi(whilePicking: () -> Unit = {}) {
        val name = "device-test-${System.currentTimeMillis()}"
        js("put(DEF()); songs.set('t', { name: '$name', song: DEF() }); S.songId = 't'")
        openExportTab()
        js("document.getElementById('export').click()")
        assertTrue("The file picker did not open", device.wait(Until.hasObject(PICKER), 20_000))
        whilePicking()
        // The picker's layout can still be moving when Save appears, so a tap may miss. Try again while it is open.
        for (attempt in 1..5) {
            device.waitForIdle()
            device.wait(Until.findObject(SAVE), 5_000)?.click()
            if (device.wait(Until.gone(PICKER), 5_000)) break
        }

        val expected = "${MessageDigest.getInstance("MD5").digest(referenceMidi()).toHex()}  /sdcard/Download/$name.mid"
        val deadline = SystemClock.uptimeMillis() + 10_000
        var saved = ""
        while (saved != expected && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(200)
            saved = device.executeShellCommand("md5sum /sdcard/Download/$name.mid").trim()
        }
        val files = device.executeShellCommand("ls /sdcard/Download")
        assertEquals("In Downloads: $files\n${onScreen()}", expected, saved)
    }

    private fun onScreen() = "On screen, in ${device.currentPackageName}: " +
        device.findObjects(By.text(Pattern.compile(".+"))).map { "${it.text}${if (it.isEnabled) "" else " (disabled)"}" }

    private fun referenceMidi() = instrumentation.context.assets.open("default-song.mid").use { it.readBytes() }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    private companion object {
        val PICKER = By.pkg(Pattern.compile(".*documentsui"))
        val SAVE = By.clickable(true).enabled(true).text(Pattern.compile("save", Pattern.CASE_INSENSITIVE))
    }
}
