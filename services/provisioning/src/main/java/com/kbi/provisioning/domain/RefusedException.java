package com.kbi.provisioning.domain;

/** A request that the state of the application or of another service does not allow. */
public class RefusedException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  private final Refusal refusal;

  /** Creates the refusal. */
  public RefusedException(Refusal refusal) {
    super("refused: " + refusal.name());
    this.refusal = refusal;
  }

  /** Creates the refusal that another failure caused. */
  public RefusedException(Refusal refusal, Throwable cause) {
    super("refused: " + refusal.name(), cause);
    this.refusal = refusal;
  }

  /** Why it was refused. */
  public Refusal refusal() {
    return refusal;
  }
}
