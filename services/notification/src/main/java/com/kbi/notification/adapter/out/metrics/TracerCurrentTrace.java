package com.kbi.notification.adapter.out.metrics;

import com.kbi.notification.application.port.out.CurrentTrace;
import io.micrometer.tracing.Tracer;
import org.jspecify.annotations.Nullable;

/** The trace of the current span. */
public class TracerCurrentTrace implements CurrentTrace {
  private final Tracer tracer;

  /** Creates the tracer current trace from its collaborators. */
  public TracerCurrentTrace(Tracer tracer) {
    this.tracer = tracer;
  }

  @Override
  public @Nullable String id() {
    var span = tracer.currentSpan();
    return span == null ? null : span.context().traceId();
  }
}
