package com.kbi.bff.domain;

/**
 * Everything bff relays, each with the service that owns it and the proof that is sent there
 * (SAD-004 API for the app). bff decides nothing about an application: it carries the caller's own
 * proof, and uses its own token only for the five steps before the app has one (PRD-004 FR-005).
 */
public enum Step {
  /** Send a one-time password. */
  SEND_CODE(Owner.ONBOARDING, Proof.SERVICE),
  /** Confirm the one-time password. */
  CONFIRM_CODE(Owner.ONBOARDING, Proof.SERVICE),
  /** Start an application. */
  START(Owner.ONBOARDING, Proof.SERVICE),
  /** A challenge for the bound device. */
  CHALLENGE(Owner.IDENTITY, Proof.SERVICE),
  /** A step token for a signed challenge. */
  STEP_TOKEN(Owner.IDENTITY, Proof.SERVICE),
  /** The status and the next action. */
  STATUS(Owner.ONBOARDING, Proof.CUSTOMER),
  /** Record a consent. */
  CONSENT(Owner.ONBOARDING, Proof.CUSTOMER),
  /** Enter customer data. */
  CUSTOMER_DATA(Owner.ONBOARDING, Proof.CUSTOMER),
  /** The options to create a passkey with. */
  PASSKEY_OPTIONS(Owner.ONBOARDING, Proof.CUSTOMER),
  /** Register the passkey. */
  PASSKEY(Owner.ONBOARDING, Proof.CUSTOMER),
  /** Submit the application. */
  SUBMIT(Owner.ONBOARDING, Proof.CUSTOMER),
  /** Accept the terms. */
  ACCEPT_TERMS(Owner.ONBOARDING, Proof.CUSTOMER),
  /** Cancel the application. */
  CANCEL(Owner.ONBOARDING, Proof.CUSTOMER),
  /** Upload a file. */
  UPLOAD(Owner.DOCUMENT, Proof.CUSTOMER),
  /** Where push messages go. */
  PUSH_TARGET(Owner.NOTIFICATION, Proof.CUSTOMER),
  /** The app received a push message. */
  PUSH_RECEIPT(Owner.NOTIFICATION, Proof.CUSTOMER);

  /** What is shown to the owner. */
  public enum Proof {
    /** The service token of bff: the app has no token yet. */
    SERVICE,
    /** The step token the app sent, unchanged. */
    CUSTOMER
  }

  private final Owner owner;
  private final Proof proof;

  Step(Owner owner, Proof proof) {
    this.owner = owner;
    this.proof = proof;
  }

  /** The service that owns the step. */
  public Owner owner() {
    return owner;
  }

  /** What is sent to it. */
  public Proof proof() {
    return proof;
  }
}
