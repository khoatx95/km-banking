package com.kbi.ekyc.domain;

/** What the vendor read from the printed card, and how sure it is. */
public record CardText(String identityNumber, String fullName, double confidence) {
  /** Never prints the data of a person. */
  @Override
  public String toString() {
    return "CardText[confidence=" + confidence + "]";
  }
}
