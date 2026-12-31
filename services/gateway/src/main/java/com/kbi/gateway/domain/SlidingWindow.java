package com.kbi.gateway.domain;

/**
 * The times of the admitted requests that are still inside the window. It counts exactly: a token
 * bucket refills during the minute and would admit more (SAD-004 Gateway counters).
 */
final class SlidingWindow {
  private final long[] times;
  private final long span;
  private int oldest;
  private int size;

  SlidingWindow(Limit limit) {
    // A limit admits at least one request; the bound is said here too, where the array is read.
    this.times = new long[Math.max(limit.count(), 1)];
    this.span = limit.window().toMillis();
  }

  /** Zero when one more request fits now; otherwise the milliseconds until the oldest leaves. */
  long untilRoom(long now) {
    while (size > 0 && times[oldest] <= now - span) {
      oldest = (oldest + 1) % times.length;
      size--;
    }
    return size < times.length ? 0 : times[oldest] + span - now;
  }

  /** Notes an admitted request; {@link #untilRoom} has said that it fits. */
  void add(long now) {
    times[(oldest + size) % times.length] = now;
    size++;
  }
}
