package com.kbi.integration.application.port.out;

import com.kbi.integration.domain.Banking;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The core banking system. Every call passes the limits of its adapter. */
public interface CoreBankingGateway {
  /** Looks for an existing customer. */
  Reply<Banking.Records> findCustomer(ProviderCall call, Banking.CustomerQuery query);

  /** Looks up the records of the application. */
  Reply<Banking.Records> findByReference(ProviderCall call);

  /** Creates the customer record. */
  Reply<Banking.Records> createCustomer(ProviderCall call, Banking.NewCustomer customer);

  /** Creates the account. */
  Reply<Banking.Records> createAccount(ProviderCall call, Banking.NewAccount account);

  /** Closes the records. */
  Reply<Banking.Records> close(ProviderCall call, Banking.Closure closure);
}
