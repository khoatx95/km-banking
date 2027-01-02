package com.kbi.document.adapter.in.web;

import com.kbi.document.domain.Refusal;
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
              Refusal.NO_CONSENT,
              new Answer(HttpStatus.FORBIDDEN, "The consent for this file is missing.")),
          Map.entry(Refusal.CLOSED, new Answer(HttpStatus.CONFLICT, "The application has ended.")),
          Map.entry(
              Refusal.NOT_TAKING,
              new Answer(HttpStatus.CONFLICT, "The recovery takes no file now.")),
          Map.entry(
              Refusal.TOO_MANY,
              new Answer(HttpStatus.CONFLICT, "The application holds as many files as it may.")),
          Map.entry(
              Refusal.OTHER_CONTENT, new Answer(HttpStatus.CONFLICT, "The ID names another file.")),
          Map.entry(
              Refusal.BAD_CONTENT,
              new Answer(
                  HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                  "The content is not a file of this kind of at most 10 MB.")),
          Map.entry(
              Refusal.BUSY,
              new Answer(HttpStatus.SERVICE_UNAVAILABLE, "Too many files are open. Try again.")),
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
