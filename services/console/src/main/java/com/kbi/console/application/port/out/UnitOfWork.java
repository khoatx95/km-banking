package com.kbi.console.application.port.out;

import java.util.function.Supplier;

/** Runs work in one database transaction. */
public interface UnitOfWork {
  /** The result of the work. */
  <T> T execute(Supplier<T> work);
}
