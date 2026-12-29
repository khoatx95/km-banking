package com.kbi.audit.application.port.out;

import org.jspecify.annotations.Nullable;

/** The trace of the current request. */
public interface CurrentTrace {
  /** The trace ID, or null outside a trace. */
  @Nullable String id();
}
