package com.kbi.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The exact text that a hash is taken over. A change of it makes every stored entry look forged, so
 * the text itself is compared and not only that two texts differ.
 */
class CanonicalJsonTest {
  @Test
  void everyKindOfValueHasOneText() {
    String json =
        new CanonicalJson()
            .number("position", 7)
            .text("actor", "a")
            .text("missing", null)
            .list("none", List.of())
            .list("one", List.of("A"))
            .list("two", List.of("A", "B"))
            .end();

    assertThat(json)
        .isEqualTo(
            "{\"position\":7,\"actor\":\"a\",\"missing\":null,"
                + "\"none\":[],\"one\":[\"A\"],\"two\":[\"A\",\"B\"]}");
  }

  @Test
  void quotesBackslashesAndControlCharactersAreEscaped() {
    String json = new CanonicalJson().text("a", "\"\\\n" + (char) 0x1f + " ~é").end();

    assertThat(json).isEqualTo("{'a':'#'###u000a#u001f ~é'}".replace('#', '\\').replace('\'', '"'));
  }
}
