package com.kbi.audit.adapter.out.storage;

import com.kbi.audit.application.port.out.SignatureStore;
import com.kbi.audit.domain.DailySignature;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * One file for each day in a volume of its own. A file is created once and never opened for writing
 * again (SAD-003 Signatures).
 */
public class FileSignatureStore implements SignatureStore {
  private static final Logger LOG = LoggerFactory.getLogger(FileSignatureStore.class);
  private static final Pattern NAME = Pattern.compile("\\d{4}-\\d{2}-\\d{2}\\.json");

  private final Path directory;
  private final JsonMapper json;

  /** Creates the file signature store from its collaborators. */
  public FileSignatureStore(Path directory, JsonMapper json) {
    this.directory = directory;
    this.json = json;
  }

  @Override
  public boolean exists(LocalDate date) {
    return Files.exists(file(date));
  }

  @Override
  public void create(DailySignature signature) {
    try {
      Files.createDirectories(directory);
      Files.writeString(
          file(signature.date()),
          json.writeValueAsString(signature),
          StandardCharsets.UTF_8,
          StandardOpenOption.CREATE_NEW,
          StandardOpenOption.WRITE);
    } catch (FileAlreadyExistsException first) {
      // The day's signature is the one the other run wrote, and it stays.
      LOG.info("{} was signed by another run first", signature.date());
    } catch (IOException failed) {
      throw new UncheckedIOException("the signature of the day could not be written", failed);
    }
  }

  @Override
  public List<DailySignature> all() {
    if (!Files.isDirectory(directory)) {
      return List.of();
    }
    try (Stream<Path> files = Files.list(directory)) {
      return files
          .map(path -> String.valueOf(path.getFileName()))
          .filter(name -> NAME.matcher(name).matches())
          .sorted()
          .map(name -> read(LocalDate.parse(name.substring(0, 10))))
          .toList();
    } catch (IOException failed) {
      throw new UncheckedIOException("the signatures could not be read", failed);
    }
  }

  private DailySignature read(LocalDate date) {
    try {
      DailySignature stored =
          json.readValue(
              Files.readString(file(date), StandardCharsets.UTF_8), DailySignature.class);
      // The date of the file is the one the verifier counts; another date inside is a change.
      return stored.date().equals(date) ? stored : unreadable(date);
    } catch (JacksonException broken) {
      return unreadable(date);
    } catch (IOException failed) {
      throw new UncheckedIOException("a signature could not be read", failed);
    }
  }

  /** A file that cannot be read fails verification instead of being passed over. */
  private static DailySignature unreadable(LocalDate date) {
    return new DailySignature(date, 0, "", "");
  }

  private Path file(LocalDate date) {
    return directory.resolve(date + ".json");
  }
}
