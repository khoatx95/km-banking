package com.kbi.bff.adapter.out.client;

import com.kbi.bff.domain.Step;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpMethod;

/** Where each step is in the contract of its owner. */
final class OwnerPaths {
  static final String APPLICATION = "/v1/applications/{applicationId}";
  private static final String RECOVERY = "/v1/recoveries/{recoveryId}";

  record Call(HttpMethod method, String path) {}

  private static final Map<Step, Call> CALLS =
      Map.ofEntries(
          Map.entry(Step.SEND_CODE, new Call(HttpMethod.POST, "/v1/phone-verifications")),
          Map.entry(
              Step.CONFIRM_CODE,
              new Call(HttpMethod.POST, "/v1/phone-verifications/{verificationId}/attempts")),
          Map.entry(Step.START, new Call(HttpMethod.POST, "/v1/applications")),
          Map.entry(Step.CHALLENGE, new Call(HttpMethod.POST, APPLICATION + "/challenges")),
          Map.entry(Step.STEP_TOKEN, new Call(HttpMethod.POST, APPLICATION + "/step-tokens")),
          Map.entry(Step.STATUS, new Call(HttpMethod.GET, APPLICATION)),
          Map.entry(Step.CONSENT, new Call(HttpMethod.POST, APPLICATION + "/consents")),
          Map.entry(Step.CUSTOMER_DATA, new Call(HttpMethod.POST, APPLICATION + "/data")),
          Map.entry(
              Step.PASSKEY_OPTIONS, new Call(HttpMethod.POST, APPLICATION + "/passkey-options")),
          Map.entry(Step.PASSKEY, new Call(HttpMethod.POST, APPLICATION + "/passkeys")),
          Map.entry(Step.SUBMIT, new Call(HttpMethod.POST, APPLICATION + "/submissions")),
          Map.entry(
              Step.ACCEPT_TERMS, new Call(HttpMethod.POST, APPLICATION + "/terms-acceptances")),
          Map.entry(Step.CANCEL, new Call(HttpMethod.POST, APPLICATION + "/cancellations")),
          Map.entry(
              Step.UPLOAD, new Call(HttpMethod.PUT, APPLICATION + "/files/{fileId}?kind={kind}")),
          Map.entry(Step.PUSH_TARGET, new Call(HttpMethod.PUT, APPLICATION + "/push-target")),
          Map.entry(
              Step.PUSH_RECEIPT,
              new Call(HttpMethod.POST, APPLICATION + "/messages/{messageId}/receipt")),
          Map.entry(
              Step.SEND_RECOVERY_CODE, new Call(HttpMethod.POST, "/v1/recovery-verifications")),
          Map.entry(
              Step.CONFIRM_RECOVERY_CODE,
              new Call(HttpMethod.POST, "/v1/recovery-verifications/{verificationId}/attempts")),
          Map.entry(Step.SUSPEND, new Call(HttpMethod.POST, "/v1/credential-suspensions")),
          Map.entry(Step.START_RECOVERY, new Call(HttpMethod.POST, "/v1/recoveries")),
          Map.entry(Step.RECOVERY_CHALLENGE, new Call(HttpMethod.POST, RECOVERY + "/challenges")),
          Map.entry(Step.RECOVERY_TOKEN, new Call(HttpMethod.POST, RECOVERY + "/tokens")),
          Map.entry(Step.RECOVERY_STATUS, new Call(HttpMethod.GET, RECOVERY + "/status")),
          Map.entry(
              Step.RECOVERY_PASSKEY_OPTIONS,
              new Call(HttpMethod.POST, RECOVERY + "/passkey-options")),
          Map.entry(Step.RECOVERY_PASSKEY, new Call(HttpMethod.POST, RECOVERY + "/passkeys")),
          Map.entry(Step.RECOVERY_CONSENT, new Call(HttpMethod.POST, RECOVERY + "/consents")),
          Map.entry(Step.RECOVERY_SUBMIT, new Call(HttpMethod.POST, RECOVERY + "/submission")),
          Map.entry(Step.RECOVERY_CANCEL, new Call(HttpMethod.POST, RECOVERY + "/cancellation")),
          Map.entry(
              Step.RECOVERY_UPLOAD,
              new Call(HttpMethod.PUT, RECOVERY + "/files/{fileId}?kind={kind}")),
          Map.entry(Step.RECOVERY_PUSH_TARGET, new Call(HttpMethod.PUT, RECOVERY + "/push-target")),
          Map.entry(
              Step.OLD_DEVICE_CHALLENGE,
              new Call(HttpMethod.POST, APPLICATION + "/recovery-challenges")),
          Map.entry(
              Step.RECOVERY_CONFIRMATION,
              new Call(HttpMethod.POST, APPLICATION + "/recovery-confirmations")),
          Map.entry(
              Step.RECOVERY_OBJECTION,
              new Call(HttpMethod.POST, APPLICATION + "/recovery-objections")),
          Map.entry(
              Step.AUTHENTICATION_CHALLENGE,
              new Call(HttpMethod.POST, APPLICATION + "/authentication-challenges")),
          Map.entry(
              Step.AUTHENTICATION, new Call(HttpMethod.POST, APPLICATION + "/authentications")));

  private OwnerPaths() {}

  static Call of(Step step) {
    return Objects.requireNonNull(CALLS.get(step), step.name());
  }
}
