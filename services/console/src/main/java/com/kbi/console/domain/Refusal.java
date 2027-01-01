package com.kbi.console.domain;

/** Why a step was refused. A page shows fixed words for each, never words of another service. */
public enum Refusal {
  /** The sign-in cannot be completed: unknown, used or late. */
  SIGN_IN,
  /** The sign-in had no second factor, or no role of this console. */
  NOT_STAFF,
  /** There is no session, or it has ended. */
  NO_SESSION,
  /** The role does not allow this. */
  FORBIDDEN,
  /** There is no such case or application. */
  UNKNOWN,
  /** The step does not apply to the present state. */
  CONFLICT,
  /** The values of the form are not accepted. */
  INVALID,
  /** Another service cannot be reached or answered without sense. */
  UNAVAILABLE,
  /** The step is the second one of two, and the person took the first. */
  SECOND_PERSON,
  /** The copy of a blocklist was not accepted, or the proposal does not wait any more. */
  COPY_REFUSED
}
