package com.kbi.ekyc.adapter.out.client;

import com.kbi.ekyc.application.model.Score;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import tools.jackson.databind.JsonNode;

/** The parts of an answer of integration. A part that is missing or impossible is no answer. */
final class Answers {
  private Answers() {}

  static Score modelScore(JsonNode found) {
    return new Score(score(found, "score"), text(found, "modelVersion"));
  }

  static double score(JsonNode found, String field) {
    JsonNode value = found.path(field);
    if (!value.isNumber() || value.asDouble() < 0 || value.asDouble() > 1) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return value.asDouble();
  }

  static String text(JsonNode found, String field) {
    String value = found.path(field).asString("");
    if (value.isEmpty() || value.length() > 200) {
      throw new RefusedException(Refusal.UNAVAILABLE);
    }
    return value;
  }

  static LocalDate born(JsonNode found) {
    try {
      return LocalDate.parse(text(found, "dateOfBirth"));
    } catch (DateTimeParseException impossible) {
      throw new RefusedException(Refusal.UNAVAILABLE, impossible);
    }
  }
}
