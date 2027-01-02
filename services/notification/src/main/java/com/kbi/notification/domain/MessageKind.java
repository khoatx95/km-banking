package com.kbi.notification.domain;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;
import org.jspecify.annotations.Nullable;

/**
 * Why a message is sent: the application needs the customer or reached its end (PRD-001 FR-038), or
 * the credentials of the customer are blocked or being recovered (PRD-005 FR-024). Every text is
 * fixed and takes no value, so no message can carry an identity number, an account number or the
 * reason of a rejection (FR-039). The wording is a placeholder for the bank's.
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
      "We could not finish your account application. Open the app for the next steps."),
  CREDENTIALS_SUSPENDED(
      "Your login is blocked",
      "The phone and passkey of your account are blocked. If you did not ask for this, contact the"
          + " bank."),
  RECOVERY_STARTED(
      "Recovery of your account started",
      "Someone started to move your account to a new phone. If this was not you, contact the bank"
          + " now."),
  RECOVERY_WAITING(
      "A new phone takes over in one day",
      "The identity check passed. In one day a new phone replaces yours. If this was not you, open"
          + " the app on your old phone and object, or contact the bank now."),
  RECOVERY_COMPLETED(
      "Your account moved to a new phone",
      "The new phone and passkey work and the old ones no longer do. If this was not you, contact"
          + " the bank now."),
  RECOVERY_REJECTED(
      "Recovery of your account refused",
      "Your account was not moved to a new phone. Open the app for the next steps or contact the"
          + " bank."),
  RECOVERY_CANCELLED(
      "Recovery of your account cancelled",
      "Your account was not moved to a new phone. If you did not expect this, contact the bank.");

  private static final Set<MessageKind> SECURITY =
      EnumSet.of(
          CREDENTIALS_SUSPENDED,
          RECOVERY_STARTED,
          RECOVERY_WAITING,
          RECOVERY_COMPLETED,
          RECOVERY_REJECTED,
          RECOVERY_CANCELLED);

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
    return this != SIGNING_REQUIRED && this != INFORMATION_REQUIRED && !security();
  }

  /**
   * Whether the message is about the credentials: it goes on every channel at once, without waiting
   * for the app to confirm the push message (PRD-005 FR-024).
   */
  public boolean security() {
    return SECURITY.contains(this);
  }

  /** The message for a change of the status of a recovery, or nothing when it has none. */
  public static Optional<MessageKind> ofRecovery(String status, @Nullable String previous) {
    if (status.equals(previous)) {
      return Optional.empty();
    }
    return switch (status) {
      // A recovery that returns to its start, for another capture, is not news.
      case "STARTED" -> previous == null ? Optional.of(RECOVERY_STARTED) : Optional.empty();
      case "WAITING" -> Optional.of(RECOVERY_WAITING);
      case "COMPLETED" -> Optional.of(RECOVERY_COMPLETED);
      case "REJECTED" -> Optional.of(RECOVERY_REJECTED);
      case "CANCELLED" -> Optional.of(RECOVERY_CANCELLED);
      default -> Optional.empty();
    };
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
