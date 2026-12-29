package com.kbi.document.application.port.in;

import com.kbi.document.application.model.Download;
import com.kbi.document.application.model.GrantRequest;
import com.kbi.document.application.model.IssuedGrant;

/** Reading a file takes a grant that works once (PRD-001 FR-021). */
public interface GrantUseCase {
  /** Gives the named reader the right to read the file once. */
  IssuedGrant issue(String issuer, GrantRequest wanted);

  /** The content of the granted file; the grant is used up. */
  Download read(String reader, String grant);
}
