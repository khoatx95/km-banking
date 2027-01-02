package com.kbi.bff.adapter.in.web;

import java.util.Optional;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** The consent to a recovery as the app sends it: the version of the text that was shown. */
record RecoveryConsentBody(@Nullable String textVersion) {
  /** Reads it strictly; empty when it cannot be read as exactly that. */
  static Optional<String> read(JsonMapper json, byte[] body) {
    try {
      RecoveryConsentBody read =
          json.readerFor(RecoveryConsentBody.class)
              .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
              .with(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
              .readValue(body);
      return Optional.ofNullable(read).map(RecoveryConsentBody::textVersion);
    } catch (JacksonException unreadable) {
      return Optional.empty();
    }
  }

  static byte[] write(JsonMapper json, String textVersion) {
    return json.writeValueAsBytes(new RecoveryConsentBody(textVersion));
  }
}
