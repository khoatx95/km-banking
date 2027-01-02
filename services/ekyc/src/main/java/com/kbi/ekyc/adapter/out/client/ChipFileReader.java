package com.kbi.ekyc.adapter.out.client;

import com.kbi.ekyc.domain.ChipData;
import com.kbi.ekyc.domain.ChipFile;
import com.kbi.ekyc.domain.ChipIntegrity;
import com.kbi.ekyc.domain.Refusal;
import com.kbi.ekyc.domain.RefusedException;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads the {@code CHIP} file that the app uploads (DEC-047). */
final class ChipFileReader {
  private static final Pattern DOCUMENT_NUMBER = Pattern.compile("[A-Z0-9]{6,20}");
  private static final Pattern IDENTITY_NUMBER = Pattern.compile("[0-9]{12}");
  private static final Pattern COUNTRY = Pattern.compile("[A-Z]{3}");
  private static final Pattern SEX = Pattern.compile("[FMX]");
  private static final Pattern GROUP_NUMBER = Pattern.compile("[1-9]|1[0-6]");

  private final JsonMapper json;

  ChipFileReader(JsonMapper json) {
    this.json = json;
  }

  /** The file; empty in the format without data groups, refused when it breaks its form. */
  Optional<ChipFile> read(String content) {
    try {
      JsonNode file = json.readTree(content);
      // The format without data groups cannot be verified: the app has to capture the chip again.
      if (!file.has("dataGroups") && file.path("identityNumber").isString()) {
        return Optional.empty();
      }
      Map<Integer, byte[]> groups = dataGroups(file.path("dataGroups"));
      byte[] personal = groups.get(ChipIntegrity.PERSONAL_GROUP);
      ChipData claimed =
          personal == null
              ? null
              : chipData(json.readTree(personal), text(file, "securityObject", 100_000));
      return Optional.of(new ChipFile(claimed, groups));
    } catch (JacksonException | DateTimeParseException | IllegalArgumentException broken) {
      throw new RefusedException(Refusal.UNREADABLE, broken);
    }
  }

  private static Map<Integer, byte[]> dataGroups(JsonNode found) {
    if (!found.isObject()) {
      throw new RefusedException(Refusal.UNREADABLE);
    }
    Map<Integer, byte[]> groups = new HashMap<>();
    for (Map.Entry<String, JsonNode> group : found.properties()) {
      if (!GROUP_NUMBER.matcher(group.getKey()).matches()) {
        throw new RefusedException(Refusal.UNREADABLE);
      }
      groups.put(
          Integer.valueOf(group.getKey()),
          Base64.getDecoder().decode(group.getValue().asString("")));
    }
    return groups;
  }

  private static ChipData chipData(JsonNode chip, String securityObject) {
    return new ChipData(
        matching(chip, "documentNumber", DOCUMENT_NUMBER),
        matching(chip, "identityNumber", IDENTITY_NUMBER),
        text(chip, "fullName", 200),
        LocalDate.parse(text(chip, "dateOfBirth", 10)),
        matching(chip, "sex", SEX),
        matching(chip, "nationality", COUNTRY),
        text(chip, "permanentAddress", 400),
        LocalDate.parse(text(chip, "dateOfExpiry", 10)),
        securityObject);
  }

  private static String text(JsonNode chip, String field, int longest) {
    String value = chip.path(field).asString("");
    if (value.isBlank() || value.length() > longest) {
      throw new RefusedException(Refusal.UNREADABLE);
    }
    return value;
  }

  private static String matching(JsonNode chip, String field, Pattern pattern) {
    String value = chip.path(field).asString("");
    if (!pattern.matcher(value).matches()) {
      throw new RefusedException(Refusal.UNREADABLE);
    }
    return value;
  }
}
