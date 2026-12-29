package com.kbi.onboarding.adapter.in.web;

import com.kbi.onboarding.domain.Refusal;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;

/** How each refusal is answered. */
final class RefusalAnswers {
  private record Answer(HttpStatus status, String detail) {}

  private static final Map<Refusal, Answer> ANSWERS =
      Map.ofEntries(
          Map.entry(
              Refusal.KEY_REUSED,
              new Answer(HttpStatus.CONFLICT, "The idempotency key belongs to another request.")),
          Map.entry(
              Refusal.NOT_ALLOWED_NOW,
              new Answer(HttpStatus.CONFLICT, "This step does not apply to the application now.")),
          Map.entry(
              Refusal.STEPS_MISSING,
              new Answer(HttpStatus.CONFLICT, "A consent or the passkey is still missing.")),
          Map.entry(
              Refusal.APPLICATION_OPEN,
              new Answer(HttpStatus.CONFLICT, "An application is already open on another device.")),
          Map.entry(
              Refusal.NEW_APPLICATIONS_OFF,
              new Answer(HttpStatus.SERVICE_UNAVAILABLE, "New applications are not accepted now.")),
          Map.entry(
              Refusal.CODE_WRONG,
              new Answer(HttpStatus.UNPROCESSABLE_CONTENT, "The code is not correct.")),
          Map.entry(
              Refusal.CODE_EXPIRED,
              new Answer(HttpStatus.GONE, "The code can no longer be used. Ask for a new one.")),
          Map.entry(
              Refusal.TOO_MANY_CODES,
              new Answer(
                  HttpStatus.TOO_MANY_REQUESTS,
                  "Too many codes were sent to this number. Try again later.")),
          Map.entry(
              Refusal.PHONE_NOT_VERIFIED,
              new Answer(HttpStatus.CONFLICT, "The phone number has not been verified.")),
          Map.entry(
              Refusal.DEVICE_CONFLICT,
              new Answer(HttpStatus.CONFLICT, "The application belongs to another device.")),
          Map.entry(
              Refusal.PASSKEY_REFUSED,
              new Answer(HttpStatus.UNPROCESSABLE_CONTENT, "The passkey was not accepted.")),
          Map.entry(
              Refusal.DATA_REFUSED, new Answer(HttpStatus.CONFLICT, "The data was not accepted.")),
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
