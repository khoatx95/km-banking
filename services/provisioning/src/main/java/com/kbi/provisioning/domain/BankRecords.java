package com.kbi.provisioning.domain;

import org.jspecify.annotations.Nullable;

/**
 * The records of an application in the core banking system.
 *
 * @param customer the reference of the customer record, once there is one
 * @param account the reference of the account, once there is one
 */
public record BankRecords(@Nullable String customer, @Nullable String account) {
  /** No record at all. */
  public static final BankRecords NONE = new BankRecords(null, null);

  /** Whether there is anything to close. */
  public boolean any() {
    return customer != null || account != null;
  }

  /** These records, completed by what is already known. */
  public BankRecords or(BankRecords known) {
    return new BankRecords(
        customer != null ? customer : known.customer(),
        account != null ? account : known.account());
  }
}
