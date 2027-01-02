package com.kbi.notification.application.service;

import com.kbi.notification.application.port.out.Messages;
import com.kbi.notification.domain.Channel;
import com.kbi.notification.domain.Message;
import com.kbi.notification.domain.MessageKind;
import com.kbi.notification.domain.Sending;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Stores a message with the tries of its channels, inside the transaction of the caller. */
final class Planner {
  private Planner() {}

  static void plan(
      Messages messages, UUID application, MessageKind kind, @Nullable UUID recovery, Instant now) {
    var message = new Message(UUID.randomUUID(), application, kind, now, recovery);
    messages.add(message);
    for (Channel channel : Channel.values()) {
      // Email tells only what ended and what concerns the credentials.
      if (channel != Channel.EMAIL || kind.terminal() || kind.security()) {
        messages.plan(message.id(), channel, 1, Sending.firstDue(channel, kind, now));
      }
    }
  }
}
