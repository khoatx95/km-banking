package com.kbi.application.domain;

import java.util.regex.Pattern;

/** The values that make up the customer data, with the shape each must have. */
public enum Field {
  /** Full name as written on the ID card. */
  FULL_NAME("fullName", "[^\\p{Cc}]{1,200}"),
  /** Number of the citizen ID card. */
  IDENTITY_NUMBER("identityNumber", "\\d{12}"),
  /** Date of birth. */
  DATE_OF_BIRTH("dateOfBirth", "\\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])"),
  /** Sex as written on the ID card. */
  SEX("sex", "[FMX]"),
  /** Nationality, ISO 3166-1 alpha-3. */
  NATIONALITY("nationality", "[A-Z]{3}"),
  /** Permanent address. */
  PERMANENT_ADDRESS("permanentAddress", "[^\\p{Cc}]{1,400}"),
  /** Current address. */
  CURRENT_ADDRESS("currentAddress", "[^\\p{Cc}]{1,400}"),
  /** Email address. */
  EMAIL("email", "[^\\s@\\p{Cc}]{1,64}@[^\\s@\\p{Cc}]{1,190}"),
  /** Occupation. */
  OCCUPATION("occupation", "[^\\p{Cc}]{1,100}");

  private final String key;
  private final Pattern shape;

  Field(String key, String shape) {
    this.key = key;
    this.shape = Pattern.compile(shape);
  }

  /** The name of the value in contracts and storage. */
  public String key() {
    return key;
  }

  /** Whether the value has the shape of this field. */
  public boolean accepts(String value) {
    return shape.matcher(value).matches() && !value.isBlank();
  }

  /** The field with the name, or an {@link IllegalArgumentException}. */
  public static Field ofKey(String key) {
    for (Field field : values()) {
      if (field.key.equals(key)) {
        return field;
      }
    }
    throw new IllegalArgumentException("no such field");
  }
}
