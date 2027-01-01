package com.kbi.gateway.adapter.out.memory;

import com.kbi.gateway.application.port.out.ClientCounters;
import com.kbi.gateway.domain.ClientWindows;
import java.time.Duration;
import java.time.Instant;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The windows of this instance, in memory. An address that was idle is removed, and so is the
 * address that was idle longest when the store is full; a restart loses all (SAD-004).
 */
public class InMemoryClientCounters implements ClientCounters {
  private record Entry(ClientWindows windows, Instant seen) {}

  private final Supplier<ClientWindows> empty;
  private final int capacity;
  private final Duration idle;
  // In the order of the last request, so the first entry was idle longest.
  private final Map<String, Entry> entries = new LinkedHashMap<>(16, 0.75f, true);

  /** Creates the store. */
  public InMemoryClientCounters(Supplier<ClientWindows> empty, int capacity, Duration idle) {
    this.empty = empty;
    this.capacity = capacity;
    this.idle = idle;
  }

  @Override
  public synchronized <R> R update(String client, Instant now, Function<ClientWindows, R> change) {
    removeIdle(now);
    Entry known = entries.get(client);
    if (known == null && entries.size() >= capacity) {
      Iterator<String> eldest = entries.keySet().iterator();
      eldest.next();
      eldest.remove();
    }
    ClientWindows windows = known == null ? empty.get() : known.windows();
    entries.put(client, new Entry(windows, now));
    return change.apply(windows);
  }

  /** How many addresses are kept. */
  public synchronized int size() {
    return entries.size();
  }

  private void removeIdle(Instant now) {
    Iterator<Entry> eldest = entries.values().iterator();
    while (eldest.hasNext() && !eldest.next().seen().plus(idle).isAfter(now)) {
      eldest.remove();
    }
  }
}
