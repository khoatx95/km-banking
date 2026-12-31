package com.kbi.screening;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/**
 * A list of the largest size is proposed and approved within the time its callers wait (FR-023).
 */
class BlocklistFullSizeIT extends Stack {
  // console waits 50 seconds for screening (SAD-004 Time limits).
  private static final Duration CALLERS_WAIT = Duration.ofSeconds(50);

  private static String[] numbers(int from) {
    return IntStream.range(from, from + 50_000)
        .mapToObj(number -> String.format("9%011d", number))
        .toArray(String[]::new);
  }

  @Test
  void theLargestListIsApprovedInTime() {
    String[] numbers = numbers(0);
    long begun = System.nanoTime();
    UUID proposed = proposed("alice", numbers);
    Duration proposing = Duration.ofNanos(System.nanoTime() - begun);
    begun = System.nanoTime();

    var approved = approve(compliance("bob"), proposed, numbers);

    Duration approving = Duration.ofNanos(System.nanoTime() - begun);
    System.out.println("FULL-SIZE proposing " + proposing + " approving " + approving);
    assertThat(approved.status()).as(approved.body()).isEqualTo(200);
    assertThat(proposing).isLessThan(CALLERS_WAIT.dividedBy(2));
    assertThat(approving).isLessThan(CALLERS_WAIT.dividedBy(2));

    // The waiting list counts against the list in force, both of the largest size (NFR-007).
    proposed("alice", numbers(25_000));
    begun = System.nanoTime();
    var waiting = api().get("/v1/blocklist-imports?status=PENDING", compliance("bob"));
    Duration listing = Duration.ofNanos(System.nanoTime() - begun);
    System.out.println("FULL-SIZE listing " + listing);
    assertThat(waiting.status()).as(waiting.body()).isEqualTo(200);
    assertThat(waiting.body()).contains("\"additions\":25000", "\"removals\":25000");
    assertThat(listing).isLessThan(Duration.ofSeconds(2));
  }
}
