package com.kbi.document.application.port.out;

import java.util.UUID;

/** The events of the document service. */
public interface Events {
  /** The customer signed the terms, as the answer to the command. */
  void termsSigned(UUID applicationId, UUID commandId, String termsDigest);

  /** The signed terms are marked as void, as the answer to the command. */
  void termsVoided(UUID applicationId, UUID commandId);
}
