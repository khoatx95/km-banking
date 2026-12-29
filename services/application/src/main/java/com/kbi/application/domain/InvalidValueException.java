package com.kbi.application.domain;

/** A value does not have the shape of its field. The value itself is never part of the message. */
public class InvalidValueException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception for the field. */
  public InvalidValueException(Field field) {
    super("the value of " + field.key() + " is not valid");
  }
}
