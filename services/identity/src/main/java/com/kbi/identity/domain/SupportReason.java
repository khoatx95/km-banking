package com.kbi.identity.domain;

import java.util.Locale;

/** Why support suspends the credentials of a customer; a closed list without free text. */
public enum SupportReason {
  /** The phone is lost. */
  LOST_DEVICE,
  /** The phone was stolen. */
  STOLEN_DEVICE,
  /** The SIM card is lost or was taken over. */
  SIM_LOST,
  /** Someone else may use the account. */
  SUSPECTED_FRAUD,
  /** The customer asked for it for another reason. */
  CUSTOMER_REQUEST;

  /** The code as the audit log writes it. */
  public String code() {
    return name().toLowerCase(Locale.ROOT).replace('_', '-');
  }
}
