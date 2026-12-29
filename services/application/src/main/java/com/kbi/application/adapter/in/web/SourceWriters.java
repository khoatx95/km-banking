package com.kbi.application.adapter.in.web;

import com.kbi.application.domain.DataSource;
import java.util.Map;
import java.util.Set;

/** Which services may write values of which source. */
public record SourceWriters(Map<DataSource, Set<String>> writers) {
  /** Keeps an unchangeable copy. */
  public SourceWriters {
    writers = Map.copyOf(writers);
  }

  boolean mayWrite(String client, DataSource source) {
    return writers.getOrDefault(source, Set.of()).contains(client);
  }
}
