package com.kbi.integration.adapter.out.provider.lane;

import com.kbi.integration.adapter.out.provider.client.corebanking.CoreBankingClient;
import com.kbi.integration.application.port.out.CoreBankingGateway;
import com.kbi.integration.domain.Banking;
import com.kbi.integration.domain.Operation;
import com.kbi.integration.domain.ProviderCall;
import com.kbi.integration.domain.Reply;

/** The corebanking client within its lanes. */
public class LanedCoreBanking implements CoreBankingGateway {
  private final Lanes lanes;
  private final CoreBankingClient client;

  /** Creates the gateway from its collaborators. */
  public LanedCoreBanking(Lanes lanes, CoreBankingClient client) {
    this.lanes = lanes;
    this.client = client;
  }

  @Override
  public Reply<Banking.Records> findCustomer(ProviderCall call, Banking.CustomerQuery query) {
    return lanes.run(Operation.FIND_CUSTOMER, attempt -> client.findCustomer(call, query));
  }

  @Override
  public Reply<Banking.Records> findByReference(ProviderCall call) {
    return lanes.run(Operation.FIND_BY_REFERENCE, attempt -> client.findByReference(call));
  }

  @Override
  public Reply<Banking.Records> createCustomer(ProviderCall call, Banking.NewCustomer customer) {
    return lanes.run(Operation.CREATE_CUSTOMER, attempt -> client.createCustomer(call, customer));
  }

  @Override
  public Reply<Banking.Records> createAccount(ProviderCall call, Banking.NewAccount account) {
    return lanes.run(Operation.CREATE_ACCOUNT, attempt -> client.createAccount(call, account));
  }

  @Override
  public Reply<Banking.Records> close(ProviderCall call, Banking.Closure closure) {
    return lanes.run(Operation.CLOSE_RECORDS, attempt -> client.close(call, closure));
  }
}
