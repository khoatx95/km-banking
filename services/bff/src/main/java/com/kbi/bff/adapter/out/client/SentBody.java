package com.kbi.bff.adapter.out.client;

import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The body while it is passed on. It tells a failure of the app, which stopped sending, from a
 * failure of the called service: only the second one counts against its breaker.
 */
final class SentBody extends FilterInputStream {
  private final long length;
  private long read;
  private volatile boolean broken;

  SentBody(InputStream in, long length) {
    super(in);
    this.length = length;
  }

  @Override
  public int read() throws IOException {
    byte[] one = new byte[1];
    return read(one, 0, 1) < 0 ? -1 : one[0] & 0xff;
  }

  @Override
  public int read(byte[] into, int offset, int count) throws IOException {
    int got;
    try {
      got = super.read(into, offset, count);
    } catch (IOException stopped) {
      broken = true;
      throw stopped;
    }
    if (got < 0) {
      broken = read < length;
    } else {
      read += got;
    }
    return got;
  }

  /** Whether the app did not send what it announced. */
  boolean broken() {
    return broken;
  }
}
