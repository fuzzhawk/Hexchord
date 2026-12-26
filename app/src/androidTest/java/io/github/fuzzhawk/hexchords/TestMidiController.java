package io.github.fuzzhawk.hexchords;

import android.media.midi.MidiDeviceService;
import android.media.midi.MidiDeviceStatus;
import android.media.midi.MidiReceiver;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;

/**
 * A virtual MIDI device. While an app is listening, it plays note 38 four times a second.
 * It is in Java because it runs in the test package's own process, and the test APK leaves out
 * libraries the app already has, the Kotlin one included.
 */
public class TestMidiController extends MidiDeviceService {
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable play = new Runnable() {
        @Override
        public void run() {
            try {
                MidiReceiver out = getOutputPortReceivers()[0];
                out.send(new byte[] {(byte) 0x90, 38, 100}, 0, 3);
                out.send(new byte[] {(byte) 0x80, 38, 0}, 0, 3);
            } catch (IOException e) {
                throw new IllegalStateException(e);
            }
            handler.postDelayed(this, 250);
        }
    };

    @Override
    public MidiReceiver[] onGetInputPortReceivers() {
        return new MidiReceiver[0];
    }

    @Override
    public void onDeviceStatusChanged(MidiDeviceStatus status) {
        handler.removeCallbacks(play);
        if (status.getOutputPortOpenCount(0) > 0) handler.post(play);
    }
}
