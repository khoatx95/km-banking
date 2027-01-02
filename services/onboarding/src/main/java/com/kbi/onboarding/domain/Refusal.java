package com.kbi.onboarding.domain;

/** Why a request is refused. */
public enum Refusal {
  /** The idempotency key was used for another request. */
  KEY_REUSED,
  /** The step does not apply in the status of the application. */
  NOT_ALLOWED_NOW,
  /** The consents or the passkey are still missing. */
  STEPS_MISSING,
  /** The phone number has an open application bound to another device. */
  APPLICATION_OPEN,
  /** New applications are switched off. */
  NEW_APPLICATIONS_OFF,
  /** The one-time password is wrong. */
  CODE_WRONG,
  /** The one-time password expired or was tried too often. */
  CODE_EXPIRED,
  /** Too many one-time passwords for the phone number. */
  TOO_MANY_CODES,
  /** The phone verification is unknown, not confirmed, too old or already used. */
  PHONE_NOT_VERIFIED,
  /** The application is bound to another device key. */
  DEVICE_CONFLICT,
  /** The passkey was not accepted. */
  PASSKEY_REFUSED,
  /** The customer data was not accepted, such as a change to a field read from the chip. */
  DATA_REFUSED,
  /** A service that the step needs cannot be used now. */
  UNAVAILABLE
}
