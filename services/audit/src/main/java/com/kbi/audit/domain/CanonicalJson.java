package com.kbi.audit.domain;

import java.util.List;
import org.jspecify.annotations.Nullable;

/** The one text form of an entry that its hash is taken over (SAD-003 Audit log). */
final class CanonicalJson {
  private final StringBuilder json = new StringBuilder("{");

  CanonicalJson text(String name, @Nullable Object value) {
    name(name);
    if (value == null) {
      json.append("null");
    } else {
      quote(value.toString());
    }
    return this;
  }

  CanonicalJson number(String name, long value) {
    name(name);
    json.append(value);
    return this;
  }

  CanonicalJson list(String name, List<String> values) {
    name(name);
    json.append('[');
    for (int index = 0; index < values.size(); index++) {
      if (index > 0) {
        json.append(',');
      }
      quote(values.get(index));
    }
    json.append(']');
    return this;
  }

  String end() {
    return json + "}";
  }

  private void name(String name) {
    if (json.length() > 1) {
      json.append(',');
    }
    quote(name);
    json.append(':');
  }

  private void quote(String value) {
    json.append('"');
    for (int index = 0; index < value.length(); index++) {
      char character = value.charAt(index);
      if (character == '"' || character == '\\') {
        json.append('\\').append(character);
      } else if (character < ' ') {
        json.append(String.format("\\u%04x", (int) character));
      } else {
        json.append(character);
      }
    }
    json.append('"');
  }
}
