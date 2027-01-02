package com.kbi.bff.domain;

/**
 * Everything bff relays, each with the service that owns it and the proof that is sent there
 * (SAD-004 API for the app). bff decides nothing about an application: it carries the caller's own
 * proof. It uses its own token only where the app has none: before the step token or the recovery
 * token, and where a signature or a phone verification in the body is the proof (PRD-004 FR-005,
 * SAD-005 API for the app).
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
  PUSH_RECEIPT(Owner.NOTIFICATION, Proof.CUSTOMER),
  /** Send a one-time password for a recovery or a suspension. */
  SEND_RECOVERY_CODE(Owner.IDENTITY, Proof.SERVICE),
  /** Confirm that one-time password. */
  CONFIRM_RECOVERY_CODE(Owner.IDENTITY, Proof.SERVICE),
  /** Suspend the customer's own credentials. */
  SUSPEND(Owner.IDENTITY, Proof.SERVICE),
  /** Start a recovery on a new device. */
  START_RECOVERY(Owner.IDENTITY, Proof.SERVICE),
  /** A challenge for the new device of a recovery. */
  RECOVERY_CHALLENGE(Owner.IDENTITY, Proof.SERVICE),
  /** A recovery token for a signed challenge. */
  RECOVERY_TOKEN(Owner.IDENTITY, Proof.SERVICE),
  /** Where the recovery is. */
  RECOVERY_STATUS(Owner.IDENTITY, Proof.CUSTOMER),
  /** The options to create the new passkey with. */
  RECOVERY_PASSKEY_OPTIONS(Owner.IDENTITY, Proof.CUSTOMER),
  /** Register the new passkey. */
  RECOVERY_PASSKEY(Owner.IDENTITY, Proof.CUSTOMER),
  /** Consent to the processing of the captures. */
  RECOVERY_CONSENT(Owner.IDENTITY, Proof.CUSTOMER),
  /** Submit the evidence of a recovery. */
  RECOVERY_SUBMIT(Owner.IDENTITY, Proof.CUSTOMER),
  /** Cancel the recovery. */
  RECOVERY_CANCEL(Owner.IDENTITY, Proof.CUSTOMER),
  /** Upload a capture of a recovery. */
  RECOVERY_UPLOAD(Owner.DOCUMENT, Proof.CUSTOMER),
  /** Where push messages go after the recovery. */
  RECOVERY_PUSH_TARGET(Owner.NOTIFICATION, Proof.CUSTOMER),
  /** A challenge for an earlier device key or passkey. */
  OLD_DEVICE_CHALLENGE(Owner.IDENTITY, Proof.SERVICE),
  /** Confirm a recovery with an earlier credential. */
  RECOVERY_CONFIRMATION(Owner.IDENTITY, Proof.SERVICE),
  /** Object to a recovery with an earlier credential. */
  RECOVERY_OBJECTION(Owner.IDENTITY, Proof.SERVICE),
  /** A challenge for an authentication. */
  AUTHENTICATION_CHALLENGE(Owner.IDENTITY, Proof.SERVICE),
  /** Check an authentication. */
  AUTHENTICATION(Owner.IDENTITY, Proof.SERVICE);

  /** What is shown to the owner. */
  public enum Proof {
    /** The service token of bff: the app has no token yet. */
    SERVICE,
    /** The step token or recovery token the app sent, unchanged. */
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
