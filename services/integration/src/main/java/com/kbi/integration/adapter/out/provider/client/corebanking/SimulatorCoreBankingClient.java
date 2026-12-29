package com.kbi.integration.adapter.out.provider.client.corebanking;

import com.kbi.integration.adapter.out.provider.http.ProviderHttp;
import com.kbi.integration.domain.Answer;
import com.kbi.integration.domain.Banking;
import com.kbi.integration.domain.ProviderCall;

/** The client of the simulated provider. */
public class SimulatorCoreBankingClient implements CoreBankingClient {
  private final ProviderHttp http;

  /** Creates the client from the connection of its adapter. */
  public SimulatorCoreBankingClient(ProviderHttp http) {
    this.http = http;
  }

  @Override
  public Answer<Banking.Records> findCustomer(ProviderCall call, Banking.CustomerQuery query) {
    return http.post("find-customer", call, query, Banking.Records.class);
  }

  @Override
  public Answer<Banking.Records> findByReference(ProviderCall call) {
    return http.post("find-by-reference", call, null, Banking.Records.class);
  }

  @Override
  public Answer<Banking.Records> createCustomer(ProviderCall call, Banking.NewCustomer customer) {
    return http.post("create-customer", call, customer, Banking.Records.class);
  }

  @Override
  public Answer<Banking.Records> createAccount(ProviderCall call, Banking.NewAccount account) {
    return http.post("create-account", call, account, Banking.Records.class);
  }

  @Override
  public Answer<Banking.Records> close(ProviderCall call, Banking.Closure closure) {
    return http.post("close", call, closure, Banking.Records.class);
  }
}
