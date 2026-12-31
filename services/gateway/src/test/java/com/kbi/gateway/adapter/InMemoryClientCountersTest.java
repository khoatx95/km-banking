package com.kbi.gateway.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import com.kbi.gateway.adapter.out.memory.InMemoryClientCounters;
import com.kbi.gateway.domain.ClientWindows;
import com.kbi.gateway.domain.Limit;
import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class InMemoryClientCountersTest {
  private static final Instant START = Instant.parse("2026-12-31T00:00:00Z");
  private final InMemoryClientCounters counters =
      new InMemoryClientCounters(
          () ->
              new ClientWindows(
                  new Limit(1, Duration.ofHours(2)), new Limit(1, Duration.ofHours(2))),
          2,
          Duration.ofMinutes(60));

  private boolean admitted(String client, Instant at) {
    return counters.update(client, at, windows -> windows.admit(at, false).isEmpty());
  }

  @Test
  void theAddressIdleLongestMakesRoomWhenTheStoreIsFull() {
    admitted("a", START);
    admitted("b", START.plusSeconds(1));
    assertThat(admitted("a", START.plusSeconds(2))).isFalse();

    admitted("c", START.plusSeconds(3));

    assertThat(counters.size()).isEqualTo(2);
    assertThat(admitted("a", START.plusSeconds(4))).isFalse();
    assertThat(admitted("b", START.plusSeconds(5))).isTrue();
  }

  @Test
  void anIdleAddressIsRemoved() {
    admitted("a", START);

    admitted("b", START.plus(Duration.ofMinutes(60)));

    assertThat(counters.size()).isEqualTo(1);
  }
}
