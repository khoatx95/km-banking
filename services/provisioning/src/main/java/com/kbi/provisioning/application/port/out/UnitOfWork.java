package com.kbi.provisioning.application.port.out;

import java.util.function.Supplier;

/** Runs work in one transaction. */
public interface UnitOfWork {
  /** Commits what the work did, or nothing of it. */
  <T> T execute(Supplier<T> work);
}
