package com.kbi.application.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class FieldTest {

  @ParameterizedTest
  @CsvSource({
    "FULL_NAME, Nguyen Van A, true",
    "IDENTITY_NUMBER, 012345678901, true",
    "IDENTITY_NUMBER, 01234567890, false",
    "IDENTITY_NUMBER, 0123456789012, false",
    "DATE_OF_BIRTH, 1990-12-31, true",
    "DATE_OF_BIRTH, 1990-13-01, false",
    "DATE_OF_BIRTH, 1990-01-32, false",
    "SEX, F, true",
    "SEX, M, true",
    "SEX, X, true",
    "SEX, Q, false",
    "NATIONALITY, VNM, true",
    "NATIONALITY, vn, false",
    "EMAIL, a@example.invalid, true",
    "EMAIL, a b@example.invalid, false",
    "OCCUPATION, Engineer, true",
  })
  void eachFieldAcceptsOnlyItsShape(Field field, String value, boolean accepted) {
    assertThat(field.accepts(value)).isEqualTo(accepted);
  }

  @Test
  void eachFieldIsFoundByItsName() {
    for (Field field : Field.values()) {
      assertThat(Field.ofKey(field.key())).isSameAs(field);
    }
    assertThatThrownBy(() -> Field.ofKey("risk")).isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void valueOfPersonIsNotWrittenByToString() {
    assertThat(new FieldValue("012345678901", DataSource.CHIP))
        .hasToString("FieldValue[source=CHIP]");
  }
}
