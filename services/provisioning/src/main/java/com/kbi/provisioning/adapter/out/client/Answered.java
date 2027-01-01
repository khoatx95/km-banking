package com.kbi.provisioning.adapter.out.client;

import com.kbi.provisioning.domain.Refusal;
import com.kbi.provisioning.domain.RefusedException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the answers of the other services; one that cannot be read is no answer. */
final class Answered {
  private static final Pattern CODE = Pattern.compile("[A-Za-z0-9_.:-]{1,60}");

  private Answered() {}

  static JsonNode object(JsonMapper json, String body) {
    try {
      JsonNode found = json.readTree(body);
      if (!found.isObject()) {
        throw unreadable();
      }
      return found;
    } catch (JacksonException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }

  static String text(JsonNode found, String field) {
    String value = found.path(field).asString("");
    if (value.isEmpty()) {
      throw unreadable();
    }
    return value;
  }

  static String code(JsonNode found, String field) {
    String value = text(found, field);
    if (!CODE.matcher(value).matches()) {
      throw unreadable();
    }
    return value;
  }

  static List<String> codes(JsonNode found, String field) {
    var codes = new ArrayList<String>();
    for (JsonNode value : array(found, field)) {
      String code = value.asString("");
      if (!CODE.matcher(code).matches()) {
        throw unreadable();
      }
      codes.add(code);
    }
    return codes;
  }

  static JsonNode array(JsonNode found, String field) {
    JsonNode value = found.path(field);
    if (!value.isArray()) {
      throw unreadable();
    }
    return value;
  }

  static double number(JsonNode found, String field) {
    JsonNode value = found.path(field);
    if (!value.isNumber()) {
      throw unreadable();
    }
    return value.asDouble();
  }

  static @Nullable Double optionalNumber(JsonNode found, String field) {
    JsonNode value = found.path(field);
    return value.isMissingNode() || value.isNull() ? null : number(found, field);
  }

  static UUID id(JsonNode found, String field) {
    try {
      return UUID.fromString(text(found, field));
    } catch (IllegalArgumentException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }

  static Instant time(JsonNode found, String field) {
    try {
      return Instant.parse(text(found, field));
    } catch (DateTimeParseException broken) {
      throw new RefusedException(Refusal.UNAVAILABLE, broken);
    }
  }

  private static RefusedException unreadable() {
    return new RefusedException(Refusal.UNAVAILABLE);
  }
}
