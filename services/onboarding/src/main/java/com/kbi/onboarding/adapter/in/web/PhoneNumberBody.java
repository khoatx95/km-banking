package com.kbi.onboarding.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

record PhoneNumberBody(@NotNull @Pattern(regexp = "\\+[1-9][0-9]{7,14}") String phoneNumber) {
  /** Never prints the number. */
  @Override
  public String toString() {
    return "PhoneNumberBody[]";
  }
}
