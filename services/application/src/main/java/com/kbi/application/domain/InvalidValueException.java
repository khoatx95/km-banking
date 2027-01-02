package com.kbi.application.domain;

/** A value does not have the shape of its field. The value itself is never part of the message. */
public class InvalidValueException extends RuntimeException {
  private static final long serialVersionUID = 1L;

  /** Creates the exception for the field. */
  public InvalidValueException(Field field) {
    this(field.key());
  }

  /** Creates the exception for the named part of a request. */
  public InvalidValueException(String name) {
    super("the value of " + name + " is not valid");
  }
}
