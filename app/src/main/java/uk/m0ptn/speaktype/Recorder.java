package uk.m0ptn.speaktype;

import android.media.MediaRecorder;

import java.io.File;

/** Records the microphone to a small .m4a (AAC, 16 kHz mono) file and tracks the loudest level. */
public class Recorder {

    final File file;
    MediaRecorder mr;
    long startedAt;
    int peak;          // loudest level seen, 0..32767
    float lastLevel;   // 0..1, for the bubble animation

    Recorder(File file) { this.file = file; }

    void start() throws Exception {
        if (file.exists()) file.delete();
        mr = new MediaRecorder();
        try {
            mr.setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION);
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            mr.setAudioChannels(1);
            mr.setAudioSamplingRate(16000);
            mr.setAudioEncodingBitRate(48000);
            mr.setOutputFile(file.getAbsolutePath());
            mr.prepare();
            mr.start();
        } catch (Exception e) {
            try { mr.release(); } catch (Exception ignored) { }
            mr = null;
            throw e;
        }
        startedAt = System.currentTimeMillis();
        peak = 0;
        lastLevel = 0;
    }

    /** Call every ~80 ms while recording. Returns 0..1. */
    float poll() {
        if (mr == null) return 0;
        int a;
        try { a = mr.getMaxAmplitude(); } catch (Exception e) { a = 0; }
        if (a > peak) peak = a;
        float lv = Math.min(1f, (float) Math.sqrt(a / 32767f) * 1.4f);
        lastLevel = lastLevel * 0.5f + lv * 0.5f;
        return lastLevel;
    }

    boolean isRecording() { return mr != null; }

    /** Stops and returns the length in ms (0 if the recording failed). */
    long stop() {
        if (mr == null) return 0;
        poll();
        long len = System.currentTimeMillis() - startedAt;
        try { mr.stop(); } catch (Exception e) { len = 0; }   // stop() throws if almost nothing was recorded
        try { mr.release(); } catch (Exception ignored) { }
        mr = null;
        return len;
    }

    void cancel() {
        stop();
        if (file.exists()) file.delete();
    }

    /** True if the recording is too short or too quiet to be worth sending (stops Whisper inventing words). */
    boolean wasSilent(long lenMs) {
        return lenMs < 500 || peak < 700 || !file.exists() || file.length() < 1500;
    }
}
