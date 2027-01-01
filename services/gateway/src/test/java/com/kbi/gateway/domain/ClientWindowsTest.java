package com.kbi.gateway.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import org.junit.jupiter.api.Test;

class ClientWindowsTest {
  private static final Instant START = Instant.parse("2026-12-31T00:00:00Z");

  private static ClientWindows windows() {
    return new ClientWindows(
        new Limit(3, Duration.ofMinutes(1)), new Limit(2, Duration.ofHours(1)));
  }

  @Test
  void theWindowSlidesAndDoesNotFollowTheFullMinute() {
    var windows = windows();
    for (int second : new int[] {50, 55, 59}) {
      assertThat(windows.admit(START.plusSeconds(second), false)).isEmpty();
    }

    assertThat(windows.admit(START.plusSeconds(61), false)).contains(Duration.ofSeconds(49));
    assertThat(windows.admit(START.plusSeconds(109), false)).contains(Duration.ofSeconds(1));
    assertThat(windows.admit(START.plusSeconds(110), false)).isEmpty();
  }

  @Test
  void refusedRequestEntersNoWindow() {
    var windows = windows();
    windows.admit(START, true);
    windows.admit(START, true);

    for (int again = 0; again < 10; again++) {
      assertThat(windows.admit(START.plusSeconds(1), true)).isPresent();
    }

    // Only the two admitted requests count against the requests of the minute.
    assertThat(windows.admit(START.plusSeconds(2), false)).isEmpty();
    assertThat(windows.admit(START.plusSeconds(3), false)).isPresent();
    assertThat(windows.admit(START.plus(Duration.ofHours(1)), true)).isEmpty();
  }

  @Test
  void oneAddressIsOneClientAndSoIsOneIpv6Network() {
    assertThat(ClientKey.of("192.0.2.1")).isEqualTo("192.0.2.1");
    assertThat(ClientKey.of("2001:db8:1:2::1"))
        .isEqualTo(ClientKey.of("2001:db8:1:2:ffff:ffff:ffff:ffff"));
    assertThat(ClientKey.of("2001:db8:1:2::1")).isNotEqualTo(ClientKey.of("2001:db8:1:3::1"));
  }

  @Test
  void requestThatLeavesTheWindowMakesRoomForOneOnly() {
    var windows = windows();
    for (int second : new int[] {50, 55, 59, 110}) {
      assertThat(windows.admit(START.plusSeconds(second), false)).isEmpty();
    }

    assertThat(windows.admit(START.plusSeconds(111), false)).contains(Duration.ofSeconds(4));
  }

  @Test
  void limitOfOneIsTheSmallest() {
    var one = new Limit(1, Duration.ofMinutes(1));
    var windows = new ClientWindows(one, one);

    assertThat(windows.admit(START, false)).isEmpty();
    assertThat(windows.admit(START, false)).contains(Duration.ofMinutes(1));
    assertThatThrownBy(() -> new Limit(0, Duration.ofMinutes(1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Limit(1, Duration.ZERO))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> new Limit(1, Duration.ofMinutes(-1)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
