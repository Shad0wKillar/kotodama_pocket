package app.kotodama.pocket;

import java.io.*;

/** Seekable PCM storage, unlinked immediately so process death also removes the audio. */
final class Recording implements AutoCloseable {
  static final int PART_BYTES = 16000 * 2 * 180;
  private final RandomAccessFile audio;
  private long position;
  private final StringBuilder transcript = new StringBuilder();
  private boolean rawOnly;

  Recording(File directory) throws IOException {
    File file = File.createTempFile("dictation-", ".pcm", directory);
    audio = new RandomAccessFile(file, "rw");
    if (!file.delete()) {
      audio.close();
      throw new IOException("Could not create private recording");
    }
  }

  void append(byte[] data, int offset, int length) throws IOException {
    audio.write(data, offset, length);
  }

  long length() throws IOException {
    return audio.length();
  }

  // Only one provider worker advances the cursor. Failed parts remain available for retry.
  Dictation.Result process(Dictation.Provider provider, String key, Dictation.Progress progress)
      throws Exception {
    long size = length();
    while (position < size) {
      if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
      audio.seek(position);
      byte[] part = new byte[(int) Math.min(PART_BYTES, size - position)];
      audio.readFully(part);
      int consumed = part.length;
      // Prefer a quiet word boundary in the last five seconds of a nonfinal part.
      if (position + consumed < size) {
        for (int end = consumed; end > part.length - 160000; end -= 640) {
          boolean quiet = true;
          for (int i = end - 640; i < end; i += 2) {
            if (Math.abs((int) (short) ((part[i] & 255) | (part[i + 1] << 8))) > 120) {
              quiet = false;
              break;
            }
          }
          if (quiet) {
            consumed = end;
            break;
          }
        }
      }
      Dictation.Result result =
          Dictation.run(
              provider,
              key,
              Capture.wave(
                  consumed == part.length ? part : java.util.Arrays.copyOf(part, consumed)),
              progress);
      if (!result.text.isEmpty()) {
        if (transcript.length() > 0) transcript.append(' ');
        transcript.append(result.text);
      }
      rawOnly |= result.rawOnly;
      position += consumed;
    }
    return new Dictation.Result(transcript.toString(), rawOnly);
  }

  public void close() {
    try {
      audio.close();
    } catch (IOException ignored) {
    }
  }
}
