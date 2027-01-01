package com.kbi.onboarding.adapter.in.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.Map;

record CustomerDataBody(
    @NotEmpty @Size(max = 30)
        Map<@NotBlank @Size(max = 60) String, @NotNull @Size(max = 500) String> values) {
  /** Never prints the values. */
  @Override
  public String toString() {
    return "CustomerDataBody[]";
  }
}
