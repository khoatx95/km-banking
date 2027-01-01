package com.kbi.console.domain;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * A blocklist as staff keep it: one identity number of 12 digits a line, at most 50,000 (PRD-004
 * FR-023). Empty lines are ignored.
 */
public final class BlocklistFile {
  /** The most numbers that a list holds. */
  public static final int MOST = 50_000;

  private static final Pattern NUMBER = Pattern.compile("[0-9]{12}");
  private static final String BYTE_ORDER_MARK = "\uFEFF";

  private BlocklistFile() {}

  /** The numbers of the file, in its order. */
  public static List<String> numbers(byte[] content) {
    String text = new String(content, StandardCharsets.UTF_8);
    if (text.startsWith(BYTE_ORDER_MARK)) {
      text = text.substring(1);
    }
    List<String> numbers = new ArrayList<>();
    List<String> lines = text.lines().toList();
    for (int index = 0; index < lines.size(); index++) {
      String line = lines.get(index).strip();
      if (line.isEmpty()) {
        continue;
      }
      if (!NUMBER.matcher(line).matches()) {
        throw new UnreadableListException(index + 1);
      }
      if (numbers.size() == MOST) {
        throw UnreadableListException.tooLong();
      }
      numbers.add(line);
    }
    return numbers;
  }
}
