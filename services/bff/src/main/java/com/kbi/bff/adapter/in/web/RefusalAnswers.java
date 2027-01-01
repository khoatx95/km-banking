package com.kbi.bff.adapter.in.web;

import com.kbi.bff.domain.Refusal;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;

/** The status and the fixed words of each refusal. */
final class RefusalAnswers {
  private record Answer(HttpStatus status, String detail) {}

  private static final Map<Refusal, Answer> ANSWERS =
      Map.ofEntries(
          Map.entry(
              Refusal.NO_STEP_TOKEN,
              new Answer(HttpStatus.UNAUTHORIZED, "This step needs the step token.")),
          Map.entry(
              Refusal.TOKEN_NOT_TAKEN,
              new Answer(HttpStatus.BAD_REQUEST, "This operation takes no token.")),
          Map.entry(
              Refusal.INVALID, new Answer(HttpStatus.BAD_REQUEST, "The request cannot be read.")),
          Map.entry(
              Refusal.UNAUTHENTICATED,
              new Answer(HttpStatus.UNAUTHORIZED, "The token was not accepted.")),
          Map.entry(
              Refusal.FORBIDDEN, new Answer(HttpStatus.FORBIDDEN, "The caller may not do this.")),
          Map.entry(
              Refusal.UNKNOWN,
              new Answer(HttpStatus.NOT_FOUND, "There is nothing at this address.")),
          Map.entry(
              Refusal.CONFLICT, new Answer(HttpStatus.CONFLICT, "The step does not apply now.")),
          Map.entry(Refusal.GONE, new Answer(HttpStatus.GONE, "This has expired.")),
          Map.entry(
              Refusal.TOO_LARGE,
              new Answer(HttpStatus.CONTENT_TOO_LARGE, "The request is too large.")),
          Map.entry(
              Refusal.UNSUPPORTED,
              new Answer(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "The content type is not accepted.")),
          Map.entry(
              Refusal.UNPROCESSABLE,
              new Answer(HttpStatus.UNPROCESSABLE_CONTENT, "The content was not accepted.")),
          Map.entry(
              Refusal.TEXT_NOT_CURRENT,
              new Answer(
                  HttpStatus.UNPROCESSABLE_CONTENT, "The consent text is not the current one.")),
          Map.entry(
              Refusal.TOO_MANY, new Answer(HttpStatus.TOO_MANY_REQUESTS, "Too many attempts.")),
          Map.entry(
              Refusal.UNAVAILABLE,
              new Answer(
                  HttpStatus.SERVICE_UNAVAILABLE, "The request could not be completed now.")));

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
