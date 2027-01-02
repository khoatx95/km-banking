package com.kbi.identity.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Who a bound device belongs to (PRD-001 FR-012 and FR-017). */
class DeviceBindingTest {
  private static final UUID SUBJECT = UUID.randomUUID();

  @Test
  void onlyTheSameCustomerWithTheSameKeyMatches() {
    var binding = new DeviceBinding(UUID.randomUUID(), SUBJECT, "key", false);

    assertThat(binding.matches(SUBJECT, "key")).isTrue();
    assertThat(binding.matches(SUBJECT, "other")).isFalse();
    assertThat(binding.matches(UUID.randomUUID(), "key")).isFalse();
  }
}
