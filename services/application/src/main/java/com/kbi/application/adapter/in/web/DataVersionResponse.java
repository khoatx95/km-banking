package com.kbi.application.adapter.in.web;

import com.kbi.application.application.model.DataVersion;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

record DataVersionResponse(
    int version, String source, Instant recordedAt, Map<String, SourcedValue> values) {
  static DataVersionResponse of(DataVersion version) {
    Map<String, SourcedValue> values = new LinkedHashMap<>();
    version
        .data()
        .fields()
        .forEach((field, value) ->
            values.put(field.key(), new SourcedValue(value.value(), value.source().name())));
    return new DataVersionResponse(
        version.version(), version.source().name(), version.recordedAt(), values);
  }

  record SourcedValue(String value, String source) {
    @Override
    public String toString() {
      return "SourcedValue[source=" + source + "]";
    }
  }
}
