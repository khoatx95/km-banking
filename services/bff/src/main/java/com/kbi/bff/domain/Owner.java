package com.kbi.bff.domain;

/** A service that owns steps of an application. */
public enum Owner {
  /** The application and its workflow. */
  ONBOARDING,
  /** The device challenge and the step token. */
  IDENTITY,
  /** Files and terms. */
  DOCUMENT,
  /** Push messages. */
  NOTIFICATION
}
