package ai.omnidot.notes;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioDeviceInfo;
import android.os.Build;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.media.audiofx.AcousticEchoCanceler;
import android.os.Process;
import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/** A single live PCM capture/playback pair owned by the microphone foreground service. */
final class PcmAudio {
    interface Events {
        void captured(byte[] pcm);
        void speaking(boolean active);
        void failed();
    }
    private final AudioRecord recorder;
    private final AudioTrack player;
    private final Events events;
    private final AudioManager manager;
    private final int priorMode;
    private final int inputRate;
    private boolean speakerSelected;
    private boolean previousSpeaker;
    private final ArrayBlockingQueue<Chunk> output = new ArrayBlockingQueue<>(96);
    private final AtomicBoolean stopped = new AtomicBoolean();
    private volatile boolean muted;
    private final Object mic = new Object();
    private boolean started;
    private volatile long micGeneration;
    private volatile long generation;
    private AcousticEchoCanceler echo;
    private final Thread capture;
    private final Thread playback;

    private static final class Chunk {
        final long generation;
        final byte[] bytes;
        Chunk(long generation, byte[] bytes) { this.generation = generation; this.bytes = bytes; }
    }

    PcmAudio(Context context, int inRate, int outRate, Events events) {
        this.events = events;
        this.inputRate = inRate;
        manager = (AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        priorMode = manager.getMode();
        int minIn = AudioRecord.getMinBufferSize(inRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int minOut = AudioTrack.getMinBufferSize(outRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minIn <= 0 || minOut <= 0) throw new IllegalStateException("Unsupported PCM format");
        recorder = new AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, inRate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, Math.max(minIn * 2, inRate / 5));
        try {
            player = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(new AudioFormat.Builder().setSampleRate(outRate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                .setTransferMode(AudioTrack.MODE_STREAM).setBufferSizeInBytes(Math.max(minOut * 2, outRate / 5)).build();
        } catch (RuntimeException ex) { recorder.release(); throw ex; }
        capture = new Thread(this::captureLoop, "OmniDot voice input");
        playback = new Thread(this::playbackLoop, "OmniDot voice output");
    }

    void start() {
        try {
            if (recorder.getState() != AudioRecord.STATE_INITIALIZED || player.getState() != AudioTrack.STATE_INITIALIZED)
                throw new IllegalStateException("Audio unavailable");
            manager.setMode(AudioManager.MODE_IN_COMMUNICATION);
            if (Build.VERSION.SDK_INT >= 31) {
                for (AudioDeviceInfo device : manager.getAvailableCommunicationDevices()) {
                    if (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) {
                        speakerSelected = manager.setCommunicationDevice(device);
                        break;
                    }
                }
            } else {
                previousSpeaker = manager.isSpeakerphoneOn();
                manager.setSpeakerphoneOn(true);
                speakerSelected = true;
            }
            if (AcousticEchoCanceler.isAvailable()) {
                echo = AcousticEchoCanceler.create(recorder.getAudioSessionId());
                if (echo != null) echo.setEnabled(true);
            }
            player.play();
            synchronized (mic) {
                started = true;
                if (!muted) startMic();
            }
            capture.start();
            playback.start();
        } catch (RuntimeException ex) { stop(); throw ex; }
    }

    private void captureLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        byte[] packet = new byte[inputRate * 2 / 25];
        try {
            while (!stopped.get()) {
                long before;
                synchronized (mic) {
                    while (muted && !stopped.get()) mic.wait();
                    if (stopped.get()) break;
                    before = micGeneration;
                }
                int read = recorder.read(packet, 0, packet.length);
                if (before != micGeneration || stopped.get()) continue;
                if (read < 0) throw new IllegalStateException("Microphone unavailable");
                if (read > 0 && !muted && !stopped.get()) events.captured(Arrays.copyOf(packet, read));
            }
        } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        catch (RuntimeException ex) { if (!stopped.get()) events.failed(); }
    }

    private void playbackLoop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        boolean speaking = false;
        try {
            while (!stopped.get()) {
                Chunk packet = output.poll(220, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (packet == null) {
                    if (speaking) { events.speaking(false); speaking = false; }
                    continue;
                }
                if (packet.generation != generation) continue;
                if (!speaking) { speaking = true; events.speaking(true); }
                int pos = 0;
                while (pos < packet.bytes.length && !stopped.get() && generation == packet.generation) {
                    int n;
                    synchronized (player) {
                        if (generation != packet.generation || stopped.get()) break;
                        n = player.write(packet.bytes, pos, packet.bytes.length - pos, AudioTrack.WRITE_NON_BLOCKING);
                    }
                    if (n < 0) throw new IllegalStateException("Playback unavailable");
                    if (n == 0) Thread.sleep(8);
                    pos += n;
                }
            }
        } catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
        catch (RuntimeException ex) { if (!stopped.get()) events.failed(); }
    }

    void enqueue(byte[] bytes) {
        if (!stopped.get() && (bytes.length > 262144 || !output.offer(new Chunk(generation, bytes)))) events.failed();
    }
    private void startMic() {
        recorder.startRecording();
        if (recorder.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
            throw new IllegalStateException("Microphone unavailable");
    }
    void mute(boolean value) {
        try {
            synchronized (mic) {
                if (stopped.get() || muted == value) return;
                micGeneration++;
                muted = value;
                if (started) {
                    if (value) recorder.stop(); else startMic();
                }
                mic.notifyAll();
            }
        } catch (RuntimeException ex) { events.failed(); }
    }
    void interrupt() {
        synchronized (player) {
            if (stopped.get()) return;
            generation++;
            output.clear();
            player.pause(); player.flush(); player.play();
        }
        events.speaking(false);
    }
    void stop() {
        if (!stopped.compareAndSet(false,true)) return;
        muted = true;
        output.clear();
        playback.interrupt();
        synchronized (mic) {
            micGeneration++;
            try { recorder.stop(); } catch (RuntimeException ignored) {}
            mic.notifyAll();
        }
        synchronized (player) {
            try { player.pause(); player.flush(); } catch (RuntimeException ignored) {}
        }
        // Release native handles after active I/O exits. Never join on the UI thread.
        try {
            if (speakerSelected) {
                if (Build.VERSION.SDK_INT >= 31) manager.clearCommunicationDevice();
                else manager.setSpeakerphoneOn(previousSpeaker);
            }
        } catch (RuntimeException ignored) {}
        try { if (manager.getMode() == AudioManager.MODE_IN_COMMUNICATION) manager.setMode(priorMode); }
        catch (RuntimeException ignored) {}
        new Thread(() -> {
            try { capture.join(1000); playback.join(1000); }
            catch (InterruptedException ex) { Thread.currentThread().interrupt(); }
            if (echo != null) echo.release();
            recorder.release(); player.release();
        }, "OmniDot audio cleanup").start();
    }
}
