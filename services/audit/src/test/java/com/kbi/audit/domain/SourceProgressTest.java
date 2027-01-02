package com.kbi.audit.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;
import org.junit.jupiter.api.Test;

class SourceProgressTest {
  private static final Instant NOW = Instant.parse("2026-03-01T10:00:00Z");
  private static final Duration PATIENCE = Duration.ofMinutes(2);

  @Test
  void theCompleteNumberStopsBeforeTheFirstMissingOne() {
    var progress = SourceProgress.unheard("risk").received(4, Set.of(1L, 2L, 4L));

    assertThat(progress.complete()).isEqualTo(2);
    assertThat(progress.highest()).isEqualTo(4);
    assertThat(progress.incomplete()).isTrue();
    assertThat(progress.received(4, Set.of(3L, 4L)).complete()).isEqualTo(4);
  }

  @Test
  void gapIsLostOnlyOnceLateDeliveryIsRuledOut() {
    var progress = SourceProgress.unheard("risk").checkpoint(3, NOW).observedAt(NOW);

    assertThat(progress.lost(NOW.plus(PATIENCE).minusSeconds(1), PATIENCE)).isFalse();
    assertThat(progress.observedAt(NOW.plusSeconds(60)).missingSince()).isEqualTo(NOW);
    assertThat(progress.lost(NOW.plus(PATIENCE), PATIENCE)).isTrue();
    var complete = progress.received(3, Set.of(1L, 2L, 3L)).observedAt(NOW.plusSeconds(90));
    assertThat(complete.missingSince()).isNull();
    assertThat(complete.lost(NOW.plus(PATIENCE), PATIENCE)).isFalse();
  }

  @Test
  void serviceWithoutCheckpointsIsSilentAfterTheLimit() {
    Duration limit = Duration.ofMinutes(5);
    var unheard = SourceProgress.unheard("risk");

    assertThat(unheard.silent(NOW.plus(limit), limit, NOW)).isFalse();
    assertThat(unheard.silent(NOW.plus(limit).plusSeconds(1), limit, NOW)).isTrue();
    assertThat(unheard.checkpoint(0, NOW.plus(limit)).silent(NOW.plus(limit), limit, NOW))
        .isFalse();
  }

  @Test
  void theWaitOfGapStartsAgainOnlyWhenTheCompleteNumberMoves() {
    var waiting = SourceProgress.unheard("risk").checkpoint(3, NOW).observedAt(NOW);

    assertThat(waiting.received(3, Set.of(3L)).missingSince()).isEqualTo(NOW);
    assertThat(waiting.received(3, Set.of(1L, 3L)).missingSince()).isNull();
  }
}
