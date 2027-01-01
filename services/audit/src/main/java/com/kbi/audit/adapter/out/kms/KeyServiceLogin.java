package com.kbi.audit.adapter.out.kms;

/** The AppRole of the audit service and the name of its signing key. */
public record KeyServiceLogin(String roleId, String secretId, String keyName) {
  @Override
  public String toString() {
    return "KeyServiceLogin[roleId=" + roleId + ", keyName=" + keyName + "]";
  }
}
