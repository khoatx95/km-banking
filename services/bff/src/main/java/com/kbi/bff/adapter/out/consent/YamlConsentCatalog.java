package com.kbi.bff.adapter.out.consent;

import com.kbi.bff.application.port.out.ConsentCatalog;
import com.kbi.bff.domain.ConsentPurpose;
import com.kbi.bff.domain.ConsentText;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Properties;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.Resource;

/**
 * The consent texts of a YAML list, one for each purpose. A missing purpose, a text without
 * approval or without its file stops the start.
 */
public final class YamlConsentCatalog implements ConsentCatalog {
  private final List<ConsentText> texts;

  /** Reads every text that the list names; each file lies beside the list. */
  public YamlConsentCatalog(Resource list) {
    this.texts = read(list);
  }

  @Override
  public List<ConsentText> current() {
    return texts.stream().filter(text -> text.purpose() != ConsentPurpose.RECOVERY).toList();
  }

  @Override
  public ConsentText recovery() {
    // The start refuses a list without it.
    return texts.stream()
        .filter(text -> text.purpose() == ConsentPurpose.RECOVERY)
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("no consent text for a recovery"));
  }

  private static List<ConsentText> read(Resource list) {
    var yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(list);
    Properties values = Objects.requireNonNull(yaml.getObject(), "consent texts");
    List<ConsentText> texts = new ArrayList<>();
    var seen = EnumSet.noneOf(ConsentPurpose.class);
    for (int i = 0; values.containsKey("texts[" + i + "].purpose"); i++) {
      String at = "texts[" + i + "].";
      var purpose = ConsentPurpose.valueOf(values.getProperty(at + "purpose"));
      if (!seen.add(purpose)) {
        throw new IllegalStateException("two consent texts for " + purpose);
      }
      try {
        texts.add(
            new ConsentText(
                purpose,
                values.getProperty(at + "version", ""),
                values.getProperty(at + "approver", ""),
                Instant.parse(values.getProperty(at + "approvedAt", "")),
                text(list, values.getProperty(at + "file", ""))));
      } catch (DateTimeParseException broken) {
        throw new IllegalStateException("a consent text has no approval time", broken);
      }
    }
    if (seen.size() != ConsentPurpose.values().length) {
      throw new IllegalStateException("every purpose needs a consent text");
    }
    return List.copyOf(texts);
  }

  private static String text(Resource list, String file) {
    try (InputStream stream = list.createRelative(file).getInputStream()) {
      return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
    } catch (IOException missing) {
      throw new UncheckedIOException("a consent text cannot be read", missing);
    }
  }
}
