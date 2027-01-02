package com.kbi.identity.domain;

/** Why a request is refused; the web adapter turns each into one answer. */
public enum Refusal {
  /** More codes were asked for than the number may get (PRD-001 FR-016). */
  TOO_MANY_CODES,
  /** No verification, application or challenge with this ID. */
  UNKNOWN,
  /** The verified number has no open account. */
  NO_ACCOUNT,
  /** The idempotency key was used for another request. */
  KEY_REUSED,
  /** The code is older than three minutes or was entered wrongly five times. */
  CODE_EXPIRED,
  /** The entered code is not the sent one. */
  CODE_WRONG,
  /** The phone number was not verified, or too long ago. */
  NOT_VERIFIED,
  /** The application is bound to another device or customer. */
  DEVICE_CONFLICT,
  /** The challenge was used or is too old. */
  CHALLENGE_SPENT,
  /** The signature is not one of the bound device. */
  SIGNATURE_WRONG,
  /** The passkey does not pass its verification (PRD-001 FR-019). */
  PASSKEY_REFUSED,
  /** The status of the recovery does not allow this step. */
  NOT_ALLOWED_NOW,
  /** The passkey or the consent that the submission needs is missing. */
  NOT_READY,
  /** A service that is needed cannot be used now. */
  UNAVAILABLE
}
