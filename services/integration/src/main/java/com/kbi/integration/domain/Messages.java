package com.kbi.integration.domain;

/** The data of the telco, push and email capabilities. */
public final class Messages {
  private Messages() {}

  /** Whose SIM owner to check. */
  public record Subscriber(String phoneNumber, String identityNumber, String fullName) {}

  /** Whether the number is registered to the person. No data of the owner is returned. */
  public enum SimOwner {
    MATCH,
    MISMATCH,
    NOT_AVAILABLE
  }

  /** A text message. */
  public record Sms(String phoneNumber, String text) {}

  /** A push message. */
  public record Push(String deviceToken, String title, String body) {}

  /** An email. */
  public record Email(String to, String subject, String body) {}
}
