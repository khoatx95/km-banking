package com.kbi.notification.adapter.out.persistence;

import com.kbi.notification.application.port.out.UnitOfWork;
import java.util.function.Supplier;
import org.springframework.transaction.annotation.Transactional;

/** Runs the work in one database transaction. */
public class TransactionalUnitOfWork implements UnitOfWork {
  @Override
  @Transactional
  public <T> T execute(Supplier<T> work) {
    return work.get();
  }
}
