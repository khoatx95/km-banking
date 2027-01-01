package com.kbi.application.domain;

import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

/**
 * The customer data of one version: every known value with its source. A change produces the next
 * version and leaves this one as it is (PRD-001 FR-013, FR-015).
 */
public record CustomerData(Map<Field, FieldValue> fields) {
  /** No value is known yet. */
  public static final CustomerData EMPTY = new CustomerData(Map.of());

  /** Keeps an unchangeable copy in the order of the fields. */
  public CustomerData {
    EnumMap<Field, FieldValue> copy = new EnumMap<>(Field.class);
    copy.putAll(fields);
    fields = Collections.unmodifiableMap(copy);
  }

  /**
   * The data after the values of one source. The chip wins over every other source, and the
   * customer wins over the printed text.
   *
   * @return empty when nothing changes
   * @throws ChipFieldException when the customer or the printed text would change a chip value
   * @throws InvalidValueException when a value does not have the shape of its field
   */
  public Optional<CustomerData> with(DataSource source, Map<Field, String> changes) {
    EnumMap<Field, FieldValue> next = new EnumMap<>(Field.class);
    next.putAll(fields);
    boolean changed = false;
    for (Map.Entry<Field, String> change : changes.entrySet()) {
      Field field = change.getKey();
      String value = change.getValue().strip();
      if (!field.accepts(value)) {
        throw new InvalidValueException(field);
      }
      FieldValue known = next.get(field);
      FieldValue proposed = new FieldValue(value, source);
      if (known != null && keeps(known, source, value)) {
        continue;
      }
      next.put(field, proposed);
      changed = true;
    }
    return changed ? Optional.of(new CustomerData(next)) : Optional.empty();
  }

  private static boolean keeps(FieldValue known, DataSource source, String value) {
    boolean same = known.value().equals(value);
    if (known.source() == DataSource.CHIP && source != DataSource.CHIP) {
      if (!same && source == DataSource.CUSTOMER) {
        throw new ChipFieldException();
      }
      return true;
    }
    if (known.source() == DataSource.CUSTOMER && source == DataSource.OCR) {
      return true;
    }
    // The same value from a weaker or equal source changes nothing; the chip confirms it.
    return same && !(source == DataSource.CHIP && known.source() != DataSource.CHIP);
  }
}
