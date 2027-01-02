package com.kbi.identity.application.service;

import com.kbi.identity.application.model.RecoveryView;
import com.kbi.identity.domain.NextAction;
import com.kbi.identity.domain.Recovery;
import com.kbi.identity.domain.RecoveryStatus;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** What the new device is told about a recovery, and how the first answer of a step is kept. */
final class RecoveryViews {
  private static final String NOTHING = "-";

  private RecoveryViews() {}

  static RecoveryView of(Recovery recovery, boolean hasPasskey) {
    RecoveryStatus status = recovery.status();
    return new RecoveryView(
        recovery.id(),
        status,
        next(recovery, hasPasskey),
        reason(recovery),
        status == RecoveryStatus.COMPLETED ? recovery.applicationId() : null);
  }

  static String kept(RecoveryView view) {
    return String.join(
        " ",
        view.recoveryId().toString(),
        view.status().name(),
        view.nextAction().name(),
        Objects.requireNonNullElse(view.reason(), NOTHING),
        view.applicationId() == null ? NOTHING : view.applicationId().toString());
  }

  static RecoveryView read(String kept) {
    List<String> parts = List.of(kept.split(" ", -1));
    return new RecoveryView(
        UUID.fromString(parts.get(0)),
        RecoveryStatus.valueOf(parts.get(1)),
        NextAction.valueOf(parts.get(2)),
        NOTHING.equals(parts.get(3)) ? null : parts.get(3),
        NOTHING.equals(parts.get(4)) ? null : UUID.fromString(parts.get(4)));
  }

  private static NextAction next(Recovery recovery, boolean hasPasskey) {
    return switch (recovery.status()) {
      case STARTED -> evidence(recovery, hasPasskey);
      case CHECKING, IN_REVIEW, WAITING -> NextAction.WAIT;
      case COMPLETED -> NextAction.SIGN_IN;
      case REJECTED, EXPIRED, CANCELLED -> NextAction.NONE;
    };
  }

  /** What is still missing before the submission. */
  private static NextAction evidence(Recovery recovery, boolean hasPasskey) {
    if (recovery.consentId() == null) {
      return NextAction.GIVE_CONSENT;
    }
    return hasPasskey ? NextAction.SUBMIT_EVIDENCE : NextAction.REGISTER_PASSKEY;
  }

  /** The same words whatever sent the recovery to review or back (PRD-005 AC-012). */
  private static @Nullable String reason(Recovery recovery) {
    return switch (recovery.status()) {
      case STARTED -> recovery.version() > 1 ? "CAPTURE_AGAIN" : null;
      case IN_REVIEW -> "UNDER_REVIEW";
      case REJECTED -> "IDENTITY_NOT_CONFIRMED";
      default -> null;
    };
  }
}
