package com.kbi.notification.adapter.in.web;

import com.kbi.notification.domain.Refusal;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.HttpStatus;

/** The status and the words of each refusal. */
final class RefusalAnswers {
  private record Answer(HttpStatus status, String detail) {}

  private static final Map<Refusal, Answer> ANSWERS =
      Map.ofEntries(
          Map.entry(Refusal.UNKNOWN, new Answer(HttpStatus.NOT_FOUND, "No such resource.")),
          Map.entry(
              Refusal.UNAVAILABLE,
              new Answer(
                  HttpStatus.SERVICE_UNAVAILABLE,
                  "The request could not be completed. Try again.")),
          Map.entry(
              Refusal.OUTCOME_UNKNOWN,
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
