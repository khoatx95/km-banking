package com.kbi.document.adapter.out.terms;

import com.kbi.document.application.port.out.TermsCatalog;
import com.kbi.document.domain.Terms;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.Resource;

/** The terms of a YAML list: a version without approval or without its text stops the start. */
public final class YamlTermsCatalog implements TermsCatalog {
  private final List<Terms> terms;

  /** Reads every version that the list names; each text lies beside the list. */
  public YamlTermsCatalog(Resource list) {
    this.terms = read(list);
  }

  @Override
  public Optional<Terms> version(String version) {
    return terms.stream().filter(found -> found.version().equals(version)).findFirst();
  }

  @Override
  public List<Terms> all() {
    return terms;
  }

  private static List<Terms> read(Resource list) {
    var yaml = new YamlPropertiesFactoryBean();
    yaml.setResources(list);
    Properties values = Objects.requireNonNull(yaml.getObject(), "terms");
    List<Terms> terms = new ArrayList<>();
    for (int i = 0; values.containsKey("versions[" + i + "].version"); i++) {
      String at = "versions[" + i + "].";
      byte[] content = text(list, values.getProperty(at + "file", ""));
      try {
        terms.add(
            new Terms(
                values.getProperty(at + "version", ""),
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content)),
                values.getProperty(at + "approver", ""),
                Instant.parse(values.getProperty(at + "approvedAt", "")),
                content));
      } catch (DateTimeParseException broken) {
        throw new IllegalStateException("a version of the terms has no approval time", broken);
      } catch (NoSuchAlgorithmException impossible) {
        throw new IllegalStateException("SHA-256 is not available", impossible);
      }
    }
    if (terms.isEmpty()) {
      throw new IllegalStateException("no version of the terms is configured");
    }
    return List.copyOf(terms);
  }

  private static byte[] text(Resource list, String file) {
    try (InputStream stream = list.createRelative(file).getInputStream()) {
      return stream.readAllBytes();
    } catch (IOException missing) {
      throw new UncheckedIOException("a text of the terms cannot be read", missing);
    }
  }
}
