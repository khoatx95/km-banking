package com.kbi.notification.application.service;

import com.kbi.notification.application.model.DueSend;
import com.kbi.notification.application.port.in.DispatchUseCase;
import com.kbi.notification.application.port.out.AuditTrail;
import com.kbi.notification.application.port.out.Contacts;
import com.kbi.notification.application.port.out.Events;
import com.kbi.notification.application.port.out.Gateway;
import com.kbi.notification.application.port.out.Messages;
import com.kbi.notification.application.port.out.Signals;
import com.kbi.notification.application.port.out.UnitOfWork;
import com.kbi.notification.domain.AuditFact;
import com.kbi.notification.domain.Message;
import com.kbi.notification.domain.RefusedException;
import com.kbi.notification.domain.SendResult;
import com.kbi.notification.domain.Sending;
import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Sends what is due. A try is taken in one transaction, sent outside any and recorded in another. A
 * try that was taken and not recorded becomes due again when its hold ends, and integration answers
 * the same reference with the stored outcome.
 */
public class DispatchService implements DispatchUseCase {
  private static final String SERVICE = "notification";

  /** Few enough that every try of a batch ends before its hold does, even at the time limits. */
  private static final int BATCH = 5;

  private final UnitOfWork unitOfWork;
  private final Messages messages;
  private final Senders senders;
  private final Records records;
  private final Clock clock;

  /** How a message leaves. */
  public record Senders(Contacts contacts, Gateway gateway) {}

  /** What is written and counted about a try. */
  public record Records(Events events, AuditTrail audit, Signals signals) {}

  /** Creates the service. */
  public DispatchService(
      UnitOfWork unitOfWork, Messages messages, Senders senders, Records records, Clock clock) {
    this.unitOfWork = unitOfWork;
    this.messages = messages;
    this.senders = senders;
    this.records = records;
    this.clock = clock;
  }

  @Override
  public int dispatchDue() {
    Instant now = clock.instant();
    List<DueSend> due =
        unitOfWork.execute(() -> messages.claim(now, now.plus(Sending.HOLD), BATCH));
    due.forEach(this::send);
    return due.size();
  }

  private void send(DueSend send) {
    record(send, result(send));
  }

  private SendResult result(DueSend send) {
    Message message = send.message();
    var contacts = senders.contacts();
    var gateway = senders.gateway();
    try {
      return switch (send.channel()) {
        case PUSH ->
            messages
                .pushTarget(message.applicationId())
                .map(token -> gateway.push(message, token))
                .orElse(SendResult.NO_TARGET);
        case SMS ->
            contacts
                .phone(message.applicationId())
                .map(number -> gateway.sms(message, number))
                .orElse(SendResult.NO_TARGET);
        case EMAIL ->
            contacts
                .email(message.applicationId())
                .map(address -> gateway.email(message, address))
                .orElse(SendResult.NO_TARGET);
      };
    } catch (RefusedException unreadable) {
      // The contact could not be read, so nothing was sent.
      return SendResult.UNAVAILABLE;
    }
  }

  private void record(DueSend send, SendResult result) {
    Instant now = clock.instant();
    unitOfWork.execute(() -> {
      messages.finished(send, result, now);
      Sending.again(send.channel(), result, send.number(), now)
          .ifPresent(
              due -> messages.plan(send.message().id(), send.channel(), send.number() + 1, due));
      if (result == SendResult.SENT) {
        records.events().messageSent(send);
      }
      if (result != SendResult.NO_TARGET) {
        records.audit().write(fact(send, result), send.message().applicationId());
      }
      return result;
    });
    records.signals().tried(send.channel(), result);
  }

  private static AuditFact fact(DueSend send, SendResult result) {
    return new AuditFact(
        SERVICE,
        "message-tried",
        result == SendResult.SENT ? "COMPLETED" : "FAILED",
        List.of(send.channel().name(), send.message().kind().name()),
        send.message().id().toString());
  }
}
