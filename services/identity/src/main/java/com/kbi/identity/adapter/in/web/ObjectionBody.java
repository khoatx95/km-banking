package com.kbi.identity.adapter.in.web;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

record ObjectionBody(@NotNull @Pattern(regexp = "\\+[1-9][0-9]{7,14}") String phoneNumber) {
  @Override
  public String toString() {
    return "ObjectionBody[]";
  }
}
