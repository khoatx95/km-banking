package com.kbi.identity.application.port.out;

/** Counts of what the service did. */
public interface Signals {
  /** A code was asked for and will be sent. */
  void codeRequested();

  /** A request for a code was refused by the limit. */
  void codeLimited();

  /** A step token was issued. */
  void stepTokenIssued();

  /** A signature or passkey was refused. */
  void proofRefused();

  /** An application was erased. */
  void erased();
}
