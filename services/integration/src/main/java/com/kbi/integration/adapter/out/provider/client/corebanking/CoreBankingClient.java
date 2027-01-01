package com.kbi.integration.adapter.out.provider.client.corebanking;

import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Banking;
import com.kbi.integration.domain.ProviderCall;

/** What a provider of this capability does; a failure is thrown. */
public interface CoreBankingClient {
  /** Looks for a customer. */
  Answer<Banking.Records> findCustomer(ProviderCall call, Banking.CustomerQuery query);

  /** Looks up the application. */
  Answer<Banking.Records> findByReference(ProviderCall call);

  /** Creates a customer. */
  Answer<Banking.Records> createCustomer(ProviderCall call, Banking.NewCustomer customer);

  /** Creates an account. */
  Answer<Banking.Records> createAccount(ProviderCall call, Banking.NewAccount account);

  /** Closes the records. */
  Answer<Banking.Records> close(ProviderCall call, Banking.Closure closure);
}
