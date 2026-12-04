package app.kotodama.pocket;

import android.media.*;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Capture {
  interface Listener {
    void finished(byte[] wav, String problem);
  }

  private static final int RATE = 16000;
  private static final int MAX_SAMPLES = RATE * 120;
  private volatile boolean stopped;

  void stop() {
    stopped = true;
  }

  void start(Listener listener) {
    new Thread(
            () -> {
              AudioRecord mic = null;
              byte[] result = null;
              String problem = null;
              try {
                int minimum =
                    AudioRecord.getMinBufferSize(
                        RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
                mic =
                    new AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        RATE,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        Math.max(4096, minimum));
                mic.startRecording();
                if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING)
                  throw new IllegalStateException();
                short[] frame = new short[1024];
                ByteArrayOutputStream pcm = new ByteArrayOutputStream();
                int peak = 0;
                while (!stopped && pcm.size() < MAX_SAMPLES * 2) {
                  int n = mic.read(frame, 0, Math.min(frame.length, MAX_SAMPLES - pcm.size() / 2));
                  if (n <= 0) throw new IllegalStateException();
                  for (int i = 0; i < n; i++) {
                    pcm.write(frame[i] & 255);
                    pcm.write((frame[i] >>> 8) & 255);
                    peak = Math.max(peak, Math.abs((int) frame[i]));
                  }
                }
                if (peak < 120 || pcm.size() < RATE / 2) problem = "No speech detected. Try again.";
                else result = wave(pcm.toByteArray());
              } catch (SecurityException permissionDenied) {
                problem = "Open Setup to allow microphone access.";
              } catch (RuntimeException error) {
                problem = "Microphone unavailable. Check microphone access and try again.";
              } finally {
                if (mic != null) mic.release();
              }
              listener.finished(result, problem);
            },
            "Pocket microphone")
        .start();
  }

  static byte[] wave(byte[] pcm) {
    ByteBuffer b = ByteBuffer.allocate(44 + pcm.length).order(ByteOrder.LITTLE_ENDIAN);
    b.putInt(0x46464952).putInt(36 + pcm.length).putInt(0x45564157).putInt(0x20746d66);
    b.putInt(16)
        .putShort((short) 1)
        .putShort((short) 1)
        .putInt(RATE)
        .putInt(RATE * 2)
        .putShort((short) 2)
        .putShort((short) 16)
        .putInt(0x61746164)
        .putInt(pcm.length)
        .put(pcm);
    return b.array();
  }
}
