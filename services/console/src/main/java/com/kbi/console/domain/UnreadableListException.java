package com.kbi.console.domain;

/** A blocklist file that is not sent. It names a line, never what the line holds. */
public class UnreadableListException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  private final int line;

  /** The line with the number that cannot be read. */
  public UnreadableListException(int line) {
    super("the list cannot be read at line " + line);
    this.line = line;
  }

  /** The file holds more than a list may. */
  public static UnreadableListException tooLong() {
    return new UnreadableListException(0);
  }

  /** The first line that is not a number; 0 when the list is too long. */
  public int line() {
    return line;
  }
}
