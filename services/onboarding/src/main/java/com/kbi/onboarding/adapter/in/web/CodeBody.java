package com.kbi.onboarding.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

record CodeBody(@NotNull @Pattern(regexp = "[0-9]{6}") String code) {
  /** Never prints the code. */
  @Override
  public String toString() {
    return "CodeBody[]";
  }
}
