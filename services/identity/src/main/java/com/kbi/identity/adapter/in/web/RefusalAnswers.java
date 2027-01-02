package com.kbi.identity.adapter.in.web;

import com.kbi.identity.domain.Refusal;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;

/** How each refusal is answered. */
final class RefusalAnswers {
  private record Answer(HttpStatus status, String detail) {}

  private static final Map<Refusal, Answer> ANSWERS =
      Map.ofEntries(
          Map.entry(
              Refusal.TOO_MANY_CODES,
              new Answer(
                  HttpStatus.TOO_MANY_REQUESTS,
                  "Too many codes were sent to this number. Try again later.")),
          Map.entry(Refusal.UNKNOWN, new Answer(HttpStatus.NOT_FOUND, "No such resource.")),
          Map.entry(
              Refusal.NO_ACCOUNT,
              new Answer(HttpStatus.NOT_FOUND, "There is no open account with this number.")),
          Map.entry(
              Refusal.KEY_REUSED,
              new Answer(HttpStatus.CONFLICT, "The idempotency key was used for another request.")),
          Map.entry(
              Refusal.CODE_EXPIRED,
              new Answer(HttpStatus.GONE, "The code can no longer be used. Ask for a new one.")),
          Map.entry(
              Refusal.CODE_WRONG,
              new Answer(HttpStatus.UNPROCESSABLE_CONTENT, "The code is not correct.")),
          Map.entry(
              Refusal.NOT_VERIFIED,
              new Answer(HttpStatus.CONFLICT, "The phone number has not been verified.")),
          Map.entry(
              Refusal.DEVICE_CONFLICT,
              new Answer(HttpStatus.CONFLICT, "The application belongs to another device.")),
          Map.entry(
              Refusal.CHALLENGE_SPENT,
              new Answer(HttpStatus.GONE, "The challenge can no longer be used.")),
          Map.entry(
              Refusal.SIGNATURE_WRONG,
              new Answer(HttpStatus.UNPROCESSABLE_CONTENT, "The signature was not accepted.")),
          Map.entry(
              Refusal.PASSKEY_REFUSED,
              new Answer(HttpStatus.UNPROCESSABLE_CONTENT, "The passkey was not accepted.")),
          Map.entry(
              Refusal.NOT_ALLOWED_NOW,
              new Answer(HttpStatus.CONFLICT, "The recovery does not allow this step now.")),
          Map.entry(
              Refusal.NOT_READY,
              new Answer(HttpStatus.CONFLICT, "The passkey or the consent is missing.")),
          Map.entry(
              Refusal.UNAVAILABLE,
              new Answer(
                  HttpStatus.SERVICE_UNAVAILABLE,
                  "The request could not be completed. Try again.")));

  private RefusalAnswers() {}

  static HttpStatus status(Refusal refusal) {
    return answer(refusal).status();
  }

  static String detail(Refusal refusal) {
    return answer(refusal).detail();
  }

  private static Answer answer(Refusal refusal) {
    return Objects.requireNonNull(ANSWERS.get(refusal), refusal.name());
  }
}
