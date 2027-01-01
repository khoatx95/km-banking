package com.kbi.application.adapter.in.web;

import com.kbi.application.domain.Field;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;
import java.util.EnumMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;

/** The values of one change; only the given ones change. Each is checked against its shape. */
record DataValuesBody(
    @Nullable @Size(max = 200) String fullName,
    @Nullable @Size(max = 12) String identityNumber,
    @Nullable @Size(max = 10) String dateOfBirth,
    @Nullable @Size(max = 1) String sex,
    @Nullable @Size(max = 3) String nationality,
    @Nullable @Size(max = 400) String permanentAddress,
    @Nullable @Size(max = 400) String currentAddress,
    @Nullable @Size(max = 256) String email,
    @Nullable @Size(max = 100) String occupation) {

  Map<Field, String> byField() {
    EnumMap<Field, String> values = new EnumMap<>(Field.class);
    put(values, Field.FULL_NAME, fullName);
    put(values, Field.IDENTITY_NUMBER, identityNumber);
    put(values, Field.DATE_OF_BIRTH, dateOfBirth);
    put(values, Field.SEX, sex);
    put(values, Field.NATIONALITY, nationality);
    put(values, Field.PERMANENT_ADDRESS, permanentAddress);
    put(values, Field.CURRENT_ADDRESS, currentAddress);
    put(values, Field.EMAIL, email);
    put(values, Field.OCCUPATION, occupation);
    return values;
  }

  @AssertTrue(message = "at least one value is required")
  boolean isNotEmpty() {
    return !byField().isEmpty();
  }

  /** Never prints the values: they are identity data. */
  @Override
  public String toString() {
    return "DataValuesBody";
  }

  private static void put(Map<Field, String> values, Field field, @Nullable String value) {
    if (value != null) {
      values.put(field, value);
    }
  }
}
