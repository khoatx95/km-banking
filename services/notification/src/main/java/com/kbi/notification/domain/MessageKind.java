package com.kbi.notification.domain;

import java.util.Arrays;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Why a message is sent: the application needs the customer or reached its end (PRD-001 FR-038).
 * Every text is fixed and takes no value, so no message can carry an identity number, an account
 * number or the reason of a rejection (FR-039). The wording is a placeholder for the bank's.
 */
public enum MessageKind {
  SIGNING_REQUIRED(
      "Your terms are ready", "Open the app to read and sign the terms of your new account."),
  INFORMATION_REQUIRED("Action needed", "Open the app to continue your account application."),
  COMPLETED("Your account is open", "Your new account is ready. Open the app to use it."),
  REJECTED(
      "About your application",
      "We cannot open an account from your application. Open the app for the next steps."),
  EXPIRED("Your application expired", "Open the app to start a new account application."),
  CANCELLED(
      "Your application was cancelled",
      "Your account application was cancelled. If you did not do this, contact the bank."),
  FAILED(
      "Your application stopped",
      "We could not finish your account application. Open the app for the next steps.");

  private final String title;
  private final String body;

  MessageKind(String title, String body) {
    this.title = title;
    this.body = body;
  }

  /**
   * The message for a change of status, or nothing when nobody has to act and nothing ended.
   *
   * @param previous the status before, or nothing when this is the first one known
   */
  public static Optional<MessageKind> of(String status, @Nullable String previous) {
    if (status.equals(previous)) {
      return Optional.empty();
    }
    return switch (status) {
      case "SIGNING_PENDING" -> Optional.of(SIGNING_REQUIRED);
      // A draft that the customer just started is not news; one that came back is.
      case "DRAFT" -> Optional.ofNullable(previous).map(before -> INFORMATION_REQUIRED);
      // Every ending has the message of the same name; other statuses have none.
      default -> Arrays.stream(values()).filter(kind -> kind.endsAs(status)).findFirst();
    };
  }

  private boolean endsAs(String status) {
    return terminal() && name().equals(status);
  }

  /** Whether the application ended, which is also told by email. */
  public boolean terminal() {
    return this != SIGNING_REQUIRED && this != INFORMATION_REQUIRED;
  }

  /** The subject of an email and the title of a push message. */
  public String title() {
    return title;
  }

  /** The text of a message on every channel. */
  public String body() {
    return body;
  }
}
