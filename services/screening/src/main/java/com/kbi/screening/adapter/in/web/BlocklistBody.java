package com.kbi.screening.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

/** The whole blocklist, as identity numbers. */
record BlocklistBody(
    @NotNull @Size(max = 50_000)
        List<@NotNull @Pattern(regexp = "\\d{12}") String> identityNumbers) {
  /** Never prints a number. */
  @Override
  public String toString() {
    return "BlocklistBody[]";
  }
}
