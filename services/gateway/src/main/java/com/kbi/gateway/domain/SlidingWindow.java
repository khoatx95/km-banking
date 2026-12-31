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
    this.times = new long[limit.count()];
    this.span = limit.window().toMillis();
  }

  /** Zero when one more request fits now; otherwise the milliseconds until the oldest leaves. */
  long untilRoom(long now) {
    while (size > 0 && times[oldest] <= now - span) {
      oldest = (oldest + 1) % times.length;
      size--;
    }
    boolean full = size > 0 && size == times.length;
    return full ? times[oldest] + span - now : 0;
  }

  /** Notes an admitted request; {@link #untilRoom} has said that it fits. */
  void add(long now) {
    times[(oldest + size) % times.length] = now;
    size++;
  }
}
