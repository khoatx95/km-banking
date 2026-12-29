package com.kbi.integration.application.port.in;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.domain.Banking;

/** Operations of the core banking system. */
public interface CoreBankingUseCase {
  /** Finds a customer. */
  Performed<Banking.Records> findCustomer(CallerRequest request, Banking.CustomerQuery query);

  /** Finds the records of the application. */
  Performed<Banking.Records> findByReference(CallerRequest request);

  /** Creates the customer record. */
  Performed<Banking.Records> createCustomer(CallerRequest request, Banking.NewCustomer customer);

  /** Creates the account. */
  Performed<Banking.Records> createAccount(CallerRequest request, Banking.NewAccount account);

  /** Closes the records. */
  Performed<Banking.Records> close(CallerRequest request, Banking.Closure closure);
}
