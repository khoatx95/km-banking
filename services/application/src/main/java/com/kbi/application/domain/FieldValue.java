package com.kbi.application.domain;

/** A value and the source it came from. */
public record FieldValue(String value, DataSource source) {
  /** Never prints the value: it is identity data. */
  @Override
  public String toString() {
    return "FieldValue[source=" + source + "]";
  }
}
