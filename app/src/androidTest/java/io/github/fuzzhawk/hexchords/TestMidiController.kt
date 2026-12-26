package io.github.fuzzhawk.hexchords

import android.media.midi.MidiDeviceService
import android.media.midi.MidiDeviceStatus
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper

/** A virtual MIDI device. While an app is listening, it plays note 38 four times a second. */
class TestMidiController : MidiDeviceService() {
    private val handler = Handler(Looper.getMainLooper())
    private val play = object : Runnable {
        override fun run() {
            outputPortReceivers[0].send(byteArrayOf(0x90.toByte(), 38, 100), 0, 3)
            outputPortReceivers[0].send(byteArrayOf(0x80.toByte(), 38, 0), 0, 3)
            handler.postDelayed(this, 250)
        }
    }

    override fun onGetInputPortReceivers() = emptyArray<MidiReceiver>()

    override fun onDeviceStatusChanged(status: MidiDeviceStatus) {
        handler.removeCallbacks(play)
        if (status.getOutputPortOpenCount(0) > 0) handler.post(play)
    }
}
