package com.kbi.notification.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/** Which change needs a message, and when each channel is tried. */
class SendingTest {
  private static final Instant AT = Instant.parse("2026-12-01T00:00:00Z");

  @Test
  void customerActionAndEndingNeedMessagesAndOtherChangesDoNot() {
    assertThat(MessageKind.of("SIGNING_PENDING", "DECISION_PENDING"))
        .contains(MessageKind.SIGNING_REQUIRED);
    assertThat(MessageKind.of("DRAFT", "IN_REVIEW")).contains(MessageKind.INFORMATION_REQUIRED);
    assertThat(MessageKind.of("DRAFT", null)).isEmpty();
    for (String ended : new String[] {"COMPLETED", "REJECTED", "EXPIRED", "CANCELLED", "FAILED"}) {
      assertThat(MessageKind.of(ended, "PROVISIONING").map(MessageKind::terminal)).contains(true);
    }
    for (String quiet : new String[] {"EKYC_PENDING", "IN_REVIEW", "MANUAL_RECOVERY"}) {
      assertThat(MessageKind.of(quiet, "DRAFT")).isEmpty();
    }
    assertThat(MessageKind.of("COMPLETED", "COMPLETED")).isEmpty();
    assertThat(MessageKind.SIGNING_REQUIRED.terminal()).isFalse();
    assertThat(MessageKind.INFORMATION_REQUIRED.terminal()).isFalse();
  }

  @Test
  void noTextTakesValueOrGivesReasonOfRejection() {
    for (MessageKind kind : MessageKind.values()) {
      assertThat(kind.title() + " " + kind.body())
          .doesNotContainPattern("[0-9%{}]")
          .doesNotContainIgnoringCase("reason")
          .doesNotContainIgnoringCase("screening")
          .doesNotContainIgnoringCase("identity number");
    }
  }

  @Test
  void theSmsWaitsFiveMinutesAndTheOthersDoNot() {
    assertThat(Sending.firstDue(Channel.SMS, MessageKind.COMPLETED, AT))
        .isEqualTo(AT.plusSeconds(300));
    assertThat(Sending.firstDue(Channel.PUSH, MessageKind.COMPLETED, AT)).isEqualTo(AT);
    assertThat(Sending.firstDue(Channel.EMAIL, MessageKind.COMPLETED, AT)).isEqualTo(AT);
    // A message about the credentials does not wait for the app (PRD-005 FR-024).
    assertThat(Sending.firstDue(Channel.SMS, MessageKind.RECOVERY_WAITING, AT)).isEqualTo(AT);
  }

  @Test
  void onlyTryThatCannotReachTwiceIsRepeatedAtMostThreeTimes() {
    for (Channel channel : Channel.values()) {
      assertThat(Sending.again(channel, SendResult.UNAVAILABLE, 2, AT))
          .contains(AT.plusSeconds(60));
      assertThat(Sending.again(channel, SendResult.UNAVAILABLE, 3, AT)).isEmpty();
      for (SendResult end :
          new SendResult[] {SendResult.SENT, SendResult.REFUSED, SendResult.NO_TARGET}) {
        assertThat(Sending.again(channel, end, 1, AT)).isEmpty();
      }
    }
    assertThat(Sending.again(Channel.PUSH, SendResult.UNKNOWN_OUTCOME, 1, AT)).isPresent();
    assertThat(Sending.again(Channel.SMS, SendResult.UNKNOWN_OUTCOME, 1, AT)).isEmpty();
    assertThat(Sending.again(Channel.EMAIL, SendResult.UNKNOWN_OUTCOME, 1, AT)).isEmpty();
  }

  @Test
  void everyMessageHasItsOwnTitleAndText() {
    assertThat(Arrays.stream(MessageKind.values()).map(MessageKind::title))
        .doesNotContain("")
        .doesNotHaveDuplicates();
    assertThat(Arrays.stream(MessageKind.values()).map(MessageKind::body))
        .doesNotContain("")
        .doesNotHaveDuplicates();
  }
}
