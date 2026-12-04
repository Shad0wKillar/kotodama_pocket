package app.kotodama.pocket;

import android.media.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class Capture {
  interface Listener {
    void finished(Recording wav, String problem);
  }

  private static final int RATE = 16000;

  private volatile boolean stopped;

  void stop() {
    stopped = true;
  }

  void start(java.io.File directory, Listener listener) {
    new Thread(
            () -> {
              AudioRecord mic = null;
              Recording result = null;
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
                result = new Recording(directory);
                byte[] frameBytes = new byte[2 * frame.length];
                int peak = 0;
                while (!stopped) {
                  int n = mic.read(frame, 0, frame.length);
                  if (n <= 0) throw new IllegalStateException();
                  for (int i = 0; i < n; i++) {
                    frameBytes[i * 2] = (byte) frame[i];
                    frameBytes[i * 2 + 1] = (byte) (frame[i] >>> 8);
                    peak = Math.max(peak, Math.abs((int) frame[i]));
                  }
                  result.append(frameBytes, 0, n * 2);
                }
                if (peak < 120 || result.length() < RATE / 2)
                  problem = "No speech detected. Try again.";
              } catch (java.io.IOException storage) {
                problem = "Recording storage unavailable. Free some space and try again.";
              } catch (SecurityException permissionDenied) {
                problem = "Open Setup to allow microphone access.";
              } catch (RuntimeException error) {
                problem = "Microphone unavailable. Check microphone access and try again.";
              } finally {
                if (mic != null) mic.release();
              }
              if (problem != null && result != null) {
                result.close();
                result = null;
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
