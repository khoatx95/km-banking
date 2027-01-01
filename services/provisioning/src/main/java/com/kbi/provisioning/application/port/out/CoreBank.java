package com.kbi.provisioning.application.port.out;

import com.kbi.provisioning.application.model.BankCall;
import com.kbi.provisioning.domain.Applicant;
import com.kbi.provisioning.domain.BankRecords;
import org.jspecify.annotations.Nullable;

/**
 * The core banking system, behind integration (PRD-002). Every method throws {@link
 * com.kbi.provisioning.domain.RefusedException} unless the system gave a definite answer.
 */
public interface CoreBank {
  /** The records the system holds for the application. */
  BankRecords lookUp(BankCall call);

  /** The customer record of an existing customer with that identity number, if there is one. */
  @Nullable String findCustomer(BankCall call, String identityNumber);

  /** Creates the customer record and returns its reference. */
  String createCustomer(BankCall call, Applicant applicant);

  /** Creates the account of the customer and returns its reference. */
  String createAccount(BankCall call, String customer);

  /** Closes the account and the customer record of the application. */
  void close(BankCall call, BankRecords records);
}
