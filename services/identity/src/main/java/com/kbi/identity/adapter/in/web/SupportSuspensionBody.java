package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** The number the customer gave to support, and why their credentials are suspended. */
record SupportSuspensionBody(
    @NotNull @Pattern(regexp = "\\+[1-9][0-9]{7,14}") String phoneNumber,
    @NotNull
        @Pattern(regexp = "LOST_DEVICE|STOLEN_DEVICE|SIM_LOST|SUSPECTED_FRAUD|CUSTOMER_REQUEST")
        String reasonCode) {
  /** Never prints the number. */
  @Override
  public String toString() {
    return "SupportSuspensionBody[" + reasonCode + "]";
  }
}
