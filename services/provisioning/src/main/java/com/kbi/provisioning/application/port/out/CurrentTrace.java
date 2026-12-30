package com.kbi.provisioning.application.port.out;

import org.jspecify.annotations.Nullable;

/** The trace of the current request or event. */
public interface CurrentTrace {
  /** The W3C trace ID, or nothing outside a trace. */
  @Nullable String id();
}
