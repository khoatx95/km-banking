package com.kbi.identity.adapter.in.web;

/** The verified number of an applicant. */
record ContactResponse(String phoneNumber) {
  /** Never prints the number. */
  @Override
  public String toString() {
    return "ContactResponse[]";
  }
}
