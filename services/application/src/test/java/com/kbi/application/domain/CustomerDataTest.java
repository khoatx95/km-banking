package com.kbi.application.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;

class CustomerDataTest {

  private static CustomerData with(
      CustomerData data, DataSource source, Field field, String value) {
    return data.with(source, Map.of(field, value)).orElseThrow();
  }

  @Test
  void theFirstValuesAreKeptWithTheirSourceAndWithoutSurroundingSpace() {
    CustomerData data =
        with(CustomerData.EMPTY, DataSource.CUSTOMER, Field.FULL_NAME, "  Nguyen Van A ");

    assertThat(data.fields())
        .containsExactly(
            Map.entry(Field.FULL_NAME, new FieldValue("Nguyen Van A", DataSource.CUSTOMER)));
    assertThat(CustomerData.EMPTY.fields()).isEmpty();
  }

  @Test
  void theSameValueAgainChangesNothing() {
    CustomerData data = with(CustomerData.EMPTY, DataSource.CUSTOMER, Field.SEX, "F");

    assertThat(data.with(DataSource.CUSTOMER, Map.of(Field.SEX, "F"))).isEmpty();
  }

  @Test
  void theCustomerCannotChangeChipValuesButMayRepeatThem() {
    CustomerData data = with(CustomerData.EMPTY, DataSource.CHIP, Field.FULL_NAME, "A");

    assertThatThrownBy(() -> data.with(DataSource.CUSTOMER, Map.of(Field.FULL_NAME, "B")))
        .isInstanceOf(ChipFieldException.class);
    assertThat(data.with(DataSource.CUSTOMER, Map.of(Field.FULL_NAME, "A"))).isEmpty();
  }

  @Test
  void theTextReadFromTheCardNeverReplacesTheChipOrTheCustomer() {
    CustomerData chip = with(CustomerData.EMPTY, DataSource.CHIP, Field.FULL_NAME, "A");
    CustomerData typed = with(CustomerData.EMPTY, DataSource.CUSTOMER, Field.FULL_NAME, "A");

    assertThat(chip.with(DataSource.OCR, Map.of(Field.FULL_NAME, "B"))).isEmpty();
    assertThat(typed.with(DataSource.OCR, Map.of(Field.FULL_NAME, "B"))).isEmpty();
  }

  @Test
  void theChipReplacesAndConfirmsWeakerSources() {
    CustomerData typed = with(CustomerData.EMPTY, DataSource.CUSTOMER, Field.FULL_NAME, "A");

    assertThat(with(typed, DataSource.CHIP, Field.FULL_NAME, "B").fields().get(Field.FULL_NAME))
        .isEqualTo(new FieldValue("B", DataSource.CHIP));
    assertThat(with(typed, DataSource.CHIP, Field.FULL_NAME, "A").fields().get(Field.FULL_NAME))
        .isEqualTo(new FieldValue("A", DataSource.CHIP));
    CustomerData chip = with(typed, DataSource.CHIP, Field.FULL_NAME, "A");
    assertThat(chip.with(DataSource.CHIP, Map.of(Field.FULL_NAME, "A"))).isEmpty();
  }

  @Test
  void theCustomerReplacesTheTextReadFromTheCard() {
    CustomerData read = with(CustomerData.EMPTY, DataSource.OCR, Field.PERMANENT_ADDRESS, "A");

    assertThat(with(read, DataSource.CUSTOMER, Field.PERMANENT_ADDRESS, "B").fields())
        .containsValue(new FieldValue("B", DataSource.CUSTOMER));
  }

  @Test
  void valueThatDoesNotHaveTheShapeOfItsFieldIsRefused() {
    assertThatThrownBy(
            () -> CustomerData.EMPTY.with(DataSource.CUSTOMER, Map.of(Field.EMAIL, "nobody")))
        .isInstanceOf(InvalidValueException.class);
    assertThatThrownBy(
            () -> CustomerData.EMPTY.with(DataSource.CUSTOMER, Map.of(Field.FULL_NAME, "   ")))
        .isInstanceOf(InvalidValueException.class);
  }

  @Test
  void theValuesDoNotAppearInText() {
    assertThat(new FieldValue("Secret", DataSource.CHIP).toString()).doesNotContain("Secret");
  }
}
