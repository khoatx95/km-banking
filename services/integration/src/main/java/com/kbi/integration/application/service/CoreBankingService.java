package com.kbi.integration.application.service;

import com.kbi.integration.application.model.CallerRequest;
import com.kbi.integration.application.model.Performed;
import com.kbi.integration.application.port.in.CoreBankingUseCase;
import com.kbi.integration.application.port.out.CoreBankingGateway;
import com.kbi.integration.domain.Banking;
import com.kbi.integration.domain.Operation;

/** Core banking operations. */
public class CoreBankingService implements CoreBankingUseCase {
  private final ProviderCalls calls;
  private final CoreBankingGateway bank;

  /** Creates the service from its collaborators. */
  public CoreBankingService(ProviderCalls calls, CoreBankingGateway bank) {
    this.calls = calls;
    this.bank = bank;
  }

  @Override
  public Performed<Banking.Records> findCustomer(
      CallerRequest request, Banking.CustomerQuery query) {
    return calls.perform(Operation.FIND_CUSTOMER, request, call -> bank.findCustomer(call, query));
  }

  @Override
  public Performed<Banking.Records> findByReference(CallerRequest request) {
    return calls.perform(Operation.FIND_BY_REFERENCE, request, call -> bank.findByReference(call));
  }

  @Override
  public Performed<Banking.Records> createCustomer(
      CallerRequest request, Banking.NewCustomer customer) {
    return calls.perform(
        Operation.CREATE_CUSTOMER, request, call -> bank.createCustomer(call, customer));
  }

  @Override
  public Performed<Banking.Records> createAccount(
      CallerRequest request, Banking.NewAccount account) {
    return calls.perform(
        Operation.CREATE_ACCOUNT, request, call -> bank.createAccount(call, account));
  }

  @Override
  public Performed<Banking.Records> close(CallerRequest request, Banking.Closure closure) {
    return calls.perform(Operation.CLOSE_RECORDS, request, call -> bank.close(call, closure));
  }
}
