package com.kbi.bff.adapter.in.web;

import com.kbi.bff.domain.ConsentChoice;
import com.kbi.bff.domain.ConsentPurpose;
import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** A consent as the app sends it. */
record ConsentBody(@Nullable ConsentPurpose purpose, @Nullable String textVersion) {
  /** What the body says; empty when it is no consent or says more than one. */
  static Optional<ConsentChoice> read(JsonMapper json, byte[] body) {
    try {
      ConsentBody read =
          json.readerFor(ConsentBody.class)
              .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
              .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
              .readValue(body);
      if (read == null || read.purpose == null || read.textVersion == null) {
        return Optional.empty();
      }
      return Optional.of(new ConsentChoice(read.purpose, read.textVersion));
    } catch (JacksonException unreadable) {
      return Optional.empty();
    }
  }

  static byte[] write(JsonMapper json, ConsentChoice choice) {
    return json.writeValueAsBytes(new ConsentBody(choice.purpose(), choice.version()));
  }
}
