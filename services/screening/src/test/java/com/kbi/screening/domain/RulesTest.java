package com.kbi.screening.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class RulesTest {
  private static final UUID ID = UUID.randomUUID();

  private static Screening screening(PossibleMatch... matches) {
    return new Screening(ID, ID, ID, Instant.EPOCH, "1", List.of(), List.of(matches));
  }

  private static PossibleMatch match(MatchSource source) {
    return new PossibleMatch(source, "list", "1", 1, "topic");
  }

  @Test
  void anyMatchMakesHitAndEachSourceIsNamedOnce() {
    assertThat(screening().outcome()).isEqualTo(Outcome.CLEAR);
    var hit =
        screening(
            match(MatchSource.WATCHLIST),
            match(MatchSource.BLOCKLIST),
            match(MatchSource.WATCHLIST));
    assertThat(hit.outcome()).isEqualTo(Outcome.HIT);
    assertThat(hit.reasonCodes()).containsExactly("blocklist-match", "watchlist-match");
  }

  @Test
  void anImportIsApprovedOnceAndByAnotherPerson() {
    var pending = new BlocklistImport(ID, 1, "alice", null);
    pending.requireApprovableBy("bob");

    assertThatThrownBy(() -> pending.requireApprovableBy("alice"))
        .isInstanceOf(RefusedException.class);
    assertThatThrownBy(() -> new BlocklistImport(ID, 1, "alice", "bob").requireApprovableBy("eve"))
        .isInstanceOf(RefusedException.class);
  }

  @Test
  void policyNeedsVersionApproverAndScore() {
    Instant at = Instant.EPOCH;

    assertThatThrownBy(() -> new ScreeningPolicy("", "a", at, 0.5, "h"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new ScreeningPolicy("1", " ", at, 0.5, "h"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new ScreeningPolicy("1", "a", at, 0, "h"))
        .isInstanceOf(IllegalStateException.class);
    assertThatThrownBy(() -> new ScreeningPolicy("1", "a", at, 1.1, "h"))
        .isInstanceOf(IllegalStateException.class);
    assertThat(new ScreeningPolicy("1", "a", at, 1, "h").minimumScore()).isEqualTo(1);
  }
}
