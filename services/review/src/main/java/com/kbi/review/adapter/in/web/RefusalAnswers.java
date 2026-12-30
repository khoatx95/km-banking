package com.kbi.review.adapter.in.web;

import com.kbi.review.domain.Refusal;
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
              Refusal.UNREADABLE,
              new Answer(HttpStatus.UNPROCESSABLE_ENTITY, "The data cannot be read.")),
          Map.entry(
              Refusal.UNAVAILABLE,
              new Answer(
                  HttpStatus.SERVICE_UNAVAILABLE,
                  "The request could not be completed. Try again.")),
          Map.entry(
              Refusal.ASSIGNED_TO_ANOTHER,
              new Answer(HttpStatus.CONFLICT, "Another reviewer holds the case.")),
          Map.entry(
              Refusal.NOT_ASSIGNED,
              new Answer(HttpStatus.CONFLICT, "The case is not held by the caller.")),
          Map.entry(
              Refusal.SAME_PERSON,
              new Answer(HttpStatus.FORBIDDEN, "Another person must confirm a proposal.")),
          Map.entry(
              Refusal.WRONG_STATE,
              new Answer(HttpStatus.CONFLICT, "The case does not allow this now.")));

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
