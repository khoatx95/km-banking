package com.kbi.audit.application.port.out;

import java.util.function.Supplier;

/** One local transaction around the work. */
public interface UnitOfWork {
  /** Runs the work in one transaction and returns its result. */
  <T> T execute(Supplier<T> work);
}
