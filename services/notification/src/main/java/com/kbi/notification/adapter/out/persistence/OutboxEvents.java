package com.kbi.notification.adapter.out.persistence;

import com.kbi.notification.application.model.DueSend;
import com.kbi.notification.application.port.out.Events;
import java.util.LinkedHashMap;
import java.util.Map;

/** The events of the service, written to the outbox. */
public class OutboxEvents implements Events {
  private final Outbox outbox;

  /** Creates the events from the outbox. */
  public OutboxEvents(Outbox outbox) {
    this.outbox = outbox;
  }

  @Override
  public void messageSent(DueSend send) {
    var message = send.message();
    // How the event tells of a message about credentials is not decided yet (DEC-048).
    if (message.kind().security()) {
      return;
    }
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("messageId", message.id().toString());
    data.put("channel", send.channel().name());
    data.put("kind", message.kind().name());
    outbox.write("message-sent", message.applicationId(), send.number(), data);
  }
}
