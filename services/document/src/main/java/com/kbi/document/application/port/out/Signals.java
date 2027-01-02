package com.kbi.document.application.port.out;

import com.kbi.document.domain.FileKind;
import com.kbi.document.domain.SigningState;

/** The measurements of the service. */
public interface Signals {
  /** A file was stored. */
  void fileStored(FileKind kind);

  /** A file was read with a grant. */
  void fileRead(String reader);

  /** A signing reached a state. */
  void signing(SigningState state);

  /** A signing could not go on, because another service cannot be used. */
  void signingPostponed();

  /** The terms that a command named are not an approved version with that digest. */
  void termsRefused();

  /** The records of an application were erased. */
  void erased();

  /** The records of a recovery were erased. */
  void recoveryErased();

  /** How many recoveries are overdue for erasure now. */
  void recoveriesOverdue(int recoveries);
}
