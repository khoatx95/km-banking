package com.kbi.document.adapter.out.kms;

/** The AppRole of the document service and the name of its wrapping key. */
public record KeyServiceLogin(String roleId, String secretId, String keyName) {
  /** Never prints the secret. */
  @Override
  public String toString() {
    return "KeyServiceLogin[roleId=" + roleId + ", keyName=" + keyName + "]";
  }
}
