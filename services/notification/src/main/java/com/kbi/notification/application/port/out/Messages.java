package com.kbi.notification.application.port.out;

import com.kbi.notification.application.model.DueSend;
import com.kbi.notification.domain.Channel;
import com.kbi.notification.domain.Message;
import com.kbi.notification.domain.SendResult;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The messages and their tries. */
public interface Messages {
  /**
   * Stores the status as the newest of the application and returns the one before, if any; a
   * sequence that is not newer changes nothing and returns the given status.
   */
  Optional<String> moved(UUID applicationId, String status, long sequence);

  /** Stores a new message. */
  void add(Message message);

  /** Plans a try of one channel. */
  void plan(UUID messageId, Channel channel, int number, Instant due);

  /** Takes the tries that are due and holds them until the time given. */
  List<DueSend> claim(Instant now, Instant holdUntil, int most);

  /** Records how a held try ended. */
  void finished(DueSend send, SendResult result, Instant at);

  /**
   * Records that the app received the message and drops its SMS; false when the application has no
   * such message.
   */
  boolean received(UUID applicationId, UUID messageId, Instant at);

  /** Where push messages of the application go, if the app said so. */
  Optional<String> pushTarget(UUID applicationId);

  /** Stores where they go. */
  void pushTarget(UUID applicationId, String deviceToken);

  /** Forgets where they go. */
  void forgetPushTarget(UUID applicationId);

  /** Gives up the push messages of the application that are still due. */
  void dropDuePushes(UUID applicationId);
}
